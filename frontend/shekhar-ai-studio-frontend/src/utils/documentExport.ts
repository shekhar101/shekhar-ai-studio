export type DocumentExportFormat = 'pdf' | 'docx' | 'xlsx' | 'pptx' | 'md' | 'txt';

const requestsFormat = (prompt: string, formatPattern: string): boolean => {
  const requestPattern = new RegExp(
    `\\b(?:as|in|into|to)\\s+(?:(?:a|an|the)\\s+)?${formatPattern}\\b` +
    `|\\b${formatPattern}\\s+(?:file|format|version|copy|document|spreadsheet|presentation)\\b` +
    `|\\b(?:export|download|save|convert)\\b.{0,30}\\b${formatPattern}\\b` +
    `|\\b(?:create|generate|make|prepare|build|write)(?:\\s+me)?\\s+(?:(?:a|an|the)\\s+)?${formatPattern}\\b` +
    `|\\b(?:give me|provide me)\\s+(?:(?:a|an|the)\\s+)?${formatPattern}\\b`,
    'i',
  );
  return requestPattern.test(prompt);
};

const FORMAT_EXTENSIONS: Record<DocumentExportFormat, string> = {
  pdf: 'pdf',
  docx: 'docx',
  xlsx: 'xlsx',
  pptx: 'pptx',
  md: 'md',
  txt: 'txt',
};

export function detectDocumentExportFormat(prompt: string): DocumentExportFormat | null {
  if (requestsFormat(prompt, '(?:pdf|portable document format)')) return 'pdf';
  if (requestsFormat(prompt, '(?:docx|doc|word)')) return 'docx';
  if (requestsFormat(prompt, '(?:xlsx|excel|spreadsheet)')) return 'xlsx';
  if (requestsFormat(prompt, '(?:pptx|ppt|power\\s?point|presentation|slides?)')) return 'pptx';
  if (requestsFormat(prompt, '(?:markdown|\\.md)')) return 'md';
  if (requestsFormat(prompt, '(?:plain text|\\.txt|text file)')) return 'txt';
  return null;
}

export function getDocumentFilename(content: string, format: DocumentExportFormat): string {
  const lines = content.split('\n');
  const titleLine = lines.find((line) => /^#{1,6}\s+\S/.test(line.trim()))
    ?? lines.find((line) => line.trim())
    ?? '';
  const title = titleLine
    .replace(/^#{1,6}\s*/, '')
    .replace(/[*_`]/g, '')
    .replace(/[^a-z0-9]+/gi, '-')
    .replace(/^-|-$/g, '')
    .toLowerCase()
    .slice(0, 80) || 'ai-generated-document';
  return `${title}.${FORMAT_EXTENSIONS[format]}`;
}

function stripMarkdown(line: string): string {
  return line
    .replace(/^\s{0,3}#{1,6}\s+/, '')
    .replace(/^\s*[-*+]\s+/, '- ')
    .replace(/^\s*\d+\.\s+/, '- ')
    .replace(/\[([^\]]+)\]\([^)]+\)/g, '$1')
    .replace(/!\[([^\]]*)\]\([^)]+\)/g, '$1')
    .replace(/[`*_~]/g, '')
    .trim();
}

function parseMarkdownTableRows(content: string): string[][] {
  return content.split(/\r?\n/)
    .filter((line) => line.includes('|'))
    .map((line) => line.trim().replace(/^\|/, '').replace(/\|$/, '').split('|').map((cell) => cell.trim()))
    .filter((cells) => cells.length > 1 && !cells.every((cell) => /^:?-{3,}:?$/.test(cell)));
}

function escapeXml(value: string): string {
  return value.replace(/[<>&'"]/g, (character) => ({
    '<': '&lt;',
    '>': '&gt;',
    '&': '&amp;',
    "'": '&apos;',
    '"': '&quot;',
  })[character]!);
}

function spreadsheetColumn(index: number): string {
  let column = '';
  let value = index + 1;
  while (value > 0) {
    const remainder = (value - 1) % 26;
    column = String.fromCharCode(65 + remainder) + column;
    value = Math.floor((value - 1) / 26);
  }
  return column;
}

async function createSpreadsheet(content: string): Promise<Blob> {
  const JSZip = (await import('jszip')).default;
  const zip = new JSZip();
  const rows = parseMarkdownTableRows(content);
  if (rows.length === 0) {
    content.split(/\r?\n/)
      .map(stripMarkdown)
      .filter(Boolean)
      .forEach((line) => rows.push([line]));
  }

  const worksheetRows = rows.map((row, rowIndex) => {
    const cells = row.map((value, columnIndex) => {
      const reference = `${spreadsheetColumn(columnIndex)}${rowIndex + 1}`;
      return `<c r="${reference}" t="inlineStr"><is><t xml:space="preserve">${escapeXml(value)}</t></is></c>`;
    }).join('');
    return `<row r="${rowIndex + 1}">${cells}</row>`;
  }).join('');

  zip.file('[Content_Types].xml', `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>`);
  zip.file('_rels/.rels', `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>`);
  zip.file('xl/workbook.xml', `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets><sheet name="Document" sheetId="1" r:id="rId1"/></sheets>
</workbook>`);
  zip.file('xl/_rels/workbook.xml.rels', `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
</Relationships>`);
  zip.file('xl/worksheets/sheet1.xml', `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetData>${worksheetRows}</sheetData>
</worksheet>`);

  return zip.generateAsync({
    type: 'blob',
    mimeType: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  });
}

async function createWordDocument(content: string): Promise<Blob> {
  const { Document, HeadingLevel, Packer, Paragraph } = await import('docx');
  const paragraphs = content.split(/\r?\n/).map((line) => {
    const heading = line.match(/^\s{0,3}(#{1,6})\s+(.+)$/);
    if (heading) {
      const headingLevel = heading[1].length === 1 ? HeadingLevel.HEADING_1
        : heading[1].length === 2 ? HeadingLevel.HEADING_2
          : HeadingLevel.HEADING_3;
      return new Paragraph({ text: stripMarkdown(heading[2]), heading: headingLevel });
    }
    const bullet = /^\s*[-*+]\s+/.test(line);
    return new Paragraph({
      text: stripMarkdown(line),
      ...(bullet ? { bullet: { level: 0 } } : {}),
    });
  });
  return Packer.toBlob(new Document({ sections: [{ children: paragraphs }] }));
}

async function createPdf(content: string): Promise<Blob> {
  const { jsPDF } = await import('jspdf');
  const pdf = new jsPDF({ unit: 'pt', format: 'a4' });
  const pageWidth = pdf.internal.pageSize.getWidth();
  const pageHeight = pdf.internal.pageSize.getHeight();
  const margin = 48;
  const bodyWidth = pageWidth - margin * 2;
  let y = margin;

  content.split(/\r?\n/).forEach((line) => {
    const heading = line.match(/^\s{0,3}(#{1,6})\s+(.+)$/);
    const text = stripMarkdown(heading ? heading[2] : line);
    if (!text) {
      y += 8;
      return;
    }

    const fontSize = heading ? (heading[1].length === 1 ? 20 : 15) : 11;
    pdf.setFont('helvetica', heading ? 'bold' : 'normal');
    pdf.setFontSize(fontSize);
    const wrappedLines = pdf.splitTextToSize(text, bodyWidth) as string[];
    const lineHeight = fontSize * 1.4;
    if (y + wrappedLines.length * lineHeight > pageHeight - margin) {
      pdf.addPage();
      y = margin;
    }
    pdf.text(wrappedLines, margin, y);
    y += wrappedLines.length * lineHeight + (heading ? 8 : 3);
  });

  return pdf.output('blob');
}

function splitIntoSlides(content: string): { title: string; body: string[] }[] {
  const sections: { title: string; body: string[] }[] = [];
  content.split(/\r?\n/).forEach((line) => {
    const heading = line.match(/^\s{0,3}#{1,2}\s+(.+)$/);
    if (heading) {
      sections.push({ title: stripMarkdown(heading[1]), body: [] });
    } else if (sections.length > 0) {
      sections[sections.length - 1].body.push(stripMarkdown(line));
    } else if (line.trim()) {
      sections.push({ title: 'Overview', body: [stripMarkdown(line)] });
    }
  });
  return sections.length > 0 ? sections : [{ title: 'Document', body: [] }];
}

async function createPresentation(content: string): Promise<Blob> {
  const PptxGenJS = (await import('pptxgenjs')).default;
  const presentation = new PptxGenJS();
  presentation.layout = 'LAYOUT_WIDE';
  presentation.author = 'Shekhar AI Studio';

  splitIntoSlides(content).forEach(({ title, body }) => {
    const slide = presentation.addSlide();
    slide.addText(title, {
      x: 0.6, y: 0.4, w: 12.1, h: 0.65,
      fontFace: 'Aptos Display', fontSize: 26, bold: true, color: '1E3A8A',
    });
    slide.addText(body.filter(Boolean).join('\n'), {
      x: 0.7, y: 1.3, w: 11.9, h: 5.5,
      fontFace: 'Aptos', fontSize: 17, color: '1F2937',
      breakLine: false, valign: 'top', fit: 'shrink',
      paraSpaceAfter: 8,
    });
  });

  return presentation.write({ outputType: 'blob' }) as Promise<Blob>;
}

function downloadBlob(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export async function downloadDocument(
  content: string,
  format: DocumentExportFormat,
  filename: string,
): Promise<void> {
  let blob: Blob;
  switch (format) {
    case 'pdf':
      blob = await createPdf(content);
      break;
    case 'docx':
      blob = await createWordDocument(content);
      break;
    case 'xlsx':
      blob = await createSpreadsheet(content);
      break;
    case 'pptx':
      blob = await createPresentation(content);
      break;
    case 'txt':
      blob = new Blob([content.split(/\r?\n/).map(stripMarkdown).join('\n')], { type: 'text/plain;charset=utf-8' });
      break;
    case 'md':
      blob = new Blob([content], { type: 'text/markdown;charset=utf-8' });
      break;
  }
  downloadBlob(blob, filename);
}
