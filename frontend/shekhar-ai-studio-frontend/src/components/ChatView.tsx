import React, { useState, useRef, useEffect, useCallback } from 'react';
import ReactMarkdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import Prism from 'prismjs';
import 'prismjs/components/prism-javascript';
import 'prismjs/components/prism-typescript';
import 'prismjs/components/prism-jsx';
import 'prismjs/components/prism-tsx';
import 'prismjs/components/prism-java';
import 'prismjs/components/prism-python';
import 'prismjs/components/prism-json';
import 'prismjs/components/prism-sql';
import 'prismjs/components/prism-bash';
import 'prismjs/components/prism-yaml';
import 'prismjs/components/prism-css';
import 'prismjs/components/prism-markdown';
import {
  Send, User, ChevronDown, ChevronUp, FileText, Download,
  Zap, Sparkles, RotateCcw, Square, Copy, Check,
  Globe, Upload, MessageSquare, Search, Layers, Image as ImageIcon, X,
} from 'lucide-react';
import AiIcon from './AiIcon';
import { chatApi } from '../services/api';
import { useDocumentStore } from '../store/documentStore';
import { useConversationStore } from '../store/conversationStore';
import type { ChatModelOptions, ConversationMessage, CitationDto } from '../types';
import {
  detectDocumentExportFormat,
  downloadDocument,
  getDocumentFilename,
  type DocumentExportFormat,
} from '../utils/documentExport';
import { clsx } from 'clsx';
import toast from 'react-hot-toast';

/* ─── Prompt templates ──────────────────────────────────────────── */
const PROMPT_TEMPLATES = [
  {
    category: 'Summarization',
    icon: '📋',
    gradient: 'from-blue-500/15 to-blue-500/15',
    border: 'border-blue-500/25',
    accent: 'text-blue-400',
    templates: [
      { label: 'Executive Summary', prompt: 'Provide a concise executive summary of the key points in this document.' },
      { label: 'Key Findings', prompt: 'What are the key findings and conclusions from this document?' },
      { label: 'Action Items', prompt: 'List all action items, tasks, and next steps mentioned in this document.' },
    ],
  },
];

/* ─── Prism token-to-React renderer (safe, no dangerouslySetInnerHTML) ─── */
function renderPrismTokens(tokens: (string | Prism.Token)[], keyPrefix = ''): React.ReactNode[] {
  return tokens.map((token, idx) => {
    const key = `${keyPrefix}-${idx}`;
    if (typeof token === 'string') {
      return token;
    }
    const className = `token ${token.type} ${Array.isArray(token.alias) ? token.alias.join(' ') : token.alias || ''}`;
    if (typeof token.content === 'string') {
      return (
        <span key={key} className={className}>
          {token.content}
        </span>
      );
    }
    if (Array.isArray(token.content)) {
      return (
        <span key={key} className={className}>
          {renderPrismTokens(token.content as (string | Prism.Token)[], key)}
        </span>
      );
    }
    return (
      <span key={key} className={className}>
        {String(token.content)}
      </span>
    );
  });
}

/* ─── Code block component ────────────────────────────────────────── */
const CodeBlock: React.FC<{ language: string; code: string }> = ({ language, code }) => {
  const [copied, setCopied] = useState(false);

  const handleCopy = async () => {
    await navigator.clipboard.writeText(code);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
    toast.success('Code copied to clipboard');
  };

  const normalizedLang = (language || 'text').toLowerCase();
  const grammar = Prism.languages[normalizedLang] || Prism.languages.text;
  const tokens = grammar ? Prism.tokenize(code, grammar) : [code];

  return (
    <div className="my-3 rounded-xl border border-[#334155] bg-[#090d16] overflow-hidden text-xs shadow-md">
      <div className="flex items-center justify-between px-3.5 py-2 bg-[#141d2e] border-b border-[#334155] text-slate-400 font-mono text-[11px]">
        <div className="flex items-center gap-2">
          <div className="flex gap-1.5">
            <div className="w-2.5 h-2.5 rounded-full bg-red-500/70" />
            <div className="w-2.5 h-2.5 rounded-full bg-yellow-500/70" />
            <div className="w-2.5 h-2.5 rounded-full bg-green-500/70" />
          </div>
          <span className="font-semibold uppercase tracking-wider text-blue-400 ml-1">{language || 'code'}</span>
        </div>
        <button
          onClick={handleCopy}
          className="flex items-center gap-1.5 text-[11px] text-slate-400 hover:text-white px-2 py-1 rounded bg-[#1e293b] hover:bg-[#334155] transition-colors cursor-pointer"
        >
          {copied ? <Check className="w-3.5 h-3.5 text-green-400" /> : <Copy className="w-3.5 h-3.5" />}
          <span>{copied ? 'Copied!' : 'Copy'}</span>
        </button>
      </div>
      <div className="p-3.5 overflow-x-auto">
        <pre className="font-mono text-xs leading-relaxed text-slate-200 m-0 p-0 bg-transparent border-0">
          <code className={`language-${normalizedLang}`}>{renderPrismTokens(tokens, 'code')}</code>
        </pre>
      </div>
    </div>
  );
};

/* ─── ReactMarkdown Renderer ──────────────────────────────────────── */
const MarkdownContent: React.FC<{ content: string; isStreaming?: boolean }> = ({ content, isStreaming }) => {
  return (
    <div className="text-sm leading-relaxed overflow-hidden text-slate-200 space-y-2">
      <ReactMarkdown
        remarkPlugins={[remarkGfm]}
        components={{
          p({ children }) {
            return <p className="mb-2.5 last:mb-0 leading-relaxed text-slate-200">{children}</p>;
          },
          h1({ children }) {
            return <h1 className="text-xl font-bold text-white mt-4 mb-2 pb-1 border-b border-[#334155] first:mt-0">{children}</h1>;
          },
          h2({ children }) {
            return <h2 className="text-lg font-bold text-white mt-3.5 mb-1.5 first:mt-0">{children}</h2>;
          },
          h3({ children }) {
            return <h3 className="text-base font-semibold text-slate-100 mt-3 mb-1 first:mt-0">{children}</h3>;
          },
          h4({ children }) {
            return <h4 className="text-xs font-bold text-blue-300 uppercase tracking-wider mt-2.5 mb-1 first:mt-0">{children}</h4>;
          },
          ul({ children }) {
            return <ul className="list-disc ml-5 pl-1 space-y-1.5 my-2 text-slate-200">{children}</ul>;
          },
          ol({ children }) {
            return <ol className="list-decimal ml-5 pl-1 space-y-1.5 my-2 text-slate-200">{children}</ol>;
          },
          li({ children }) {
            return <li className="leading-relaxed pl-0.5">{children}</li>;
          },
          blockquote({ children }) {
            return (
              <blockquote className="border-l-4 border-blue-500 bg-blue-500/10 px-3.5 py-2 rounded-r-lg text-slate-300 italic my-2.5 text-xs leading-relaxed">
                {children}
              </blockquote>
            );
          },
          hr() {
            return <hr className="border-[#334155] my-3.5" />;
          },
          a({ href, children }) {
            return (
              <a
                href={href}
                target="_blank"
                rel="noopener noreferrer"
                className="text-blue-400 hover:text-blue-300 underline underline-offset-2 transition-colors font-medium"
              >
                {children}
              </a>
            );
          },
          strong({ children }) {
            return <strong className="font-semibold text-white">{children}</strong>;
          },
          em({ children }) {
            return <em className="italic text-slate-300">{children}</em>;
          },
          del({ children }) {
            return <del className="line-through text-slate-400">{children}</del>;
          },
          table({ children }) {
            return (
              <div className="my-3 overflow-x-auto rounded-xl border border-[#334155] shadow-sm">
                <table className="min-w-full divide-y divide-[#334155] text-left text-xs">{children}</table>
              </div>
            );
          },
          thead({ children }) {
            return <thead className="bg-[#141d2e]">{children}</thead>;
          },
          tbody({ children }) {
            return <tbody className="divide-y divide-[#1e293b] bg-[#090d16]">{children}</tbody>;
          },
          th({ children }) {
            return <th className="px-3.5 py-2.5 font-semibold text-white">{children}</th>;
          },
          td({ children }) {
            return <td className="px-3.5 py-2 text-slate-300">{children}</td>;
          },
          code({ className, children, ...props }) {
            const match = /language-(\w+)/.exec(className || '');
            const codeString = String(children).replace(/\n$/, '');
            const isMultiLine = codeString.includes('\n');
            if (match || isMultiLine) {
              return <CodeBlock language={match ? match[1] : ''} code={codeString} />;
            }
            return (
              <code className="px-1.5 py-0.5 mx-0.5 bg-[#090d16] text-blue-300 rounded text-[13px] font-mono border border-[#334155]">
                {children}
              </code>
            );
          },
          pre({ children }) {
            return <>{children}</>;
          },
        }}
      >
        {content}
      </ReactMarkdown>
      {isStreaming && <span className="cursor-blink" />}
    </div>
  );
};

/* ─── Citation card ─────────────────────────────────────────────── */
const CitationCard: React.FC<{ citation: CitationDto; index: number }> = ({ citation, index }) => {
  const [expanded, setExpanded] = useState(false);
  const webUrl = typeof citation.metadata?.url === 'string' ? citation.metadata.url : null;
  const isWebSource = citation.metadata?.sourceType === 'web';
  const score = citation.similarityScore ?? 0;
  const pct = (score * 100).toFixed(0);
  const barColor = score >= 0.8 ? 'bg-emerald-500' : score >= 0.6 ? 'bg-amber-500' : 'bg-red-500';
  const textColor = score >= 0.8 ? 'text-emerald-400' : score >= 0.6 ? 'text-amber-400' : 'text-red-400';

  const ext = citation.fileName?.split('.').pop()?.toLowerCase();
  const extColors: Record<string, string> = { pdf: 'text-red-400', docx: 'text-blue-400', csv: 'text-green-400', md: 'text-blue-400' };

  return (
    <div className="border border-[#334155] rounded-xl overflow-hidden bg-[#0f172a] hover:border-[#475569] transition-colors">
      <button
        onClick={() => setExpanded(!expanded)}
        className="w-full flex items-center gap-2.5 p-2.5 text-left cursor-pointer"
      >
        <span className="flex-shrink-0 w-5 h-5 bg-blue-500/15 text-blue-400 rounded-md text-xs flex items-center justify-center font-bold border border-blue-500/20">
          {index + 1}
        </span>
        <div className="flex-1 min-w-0">
          <div className="flex items-center gap-1.5">
            {isWebSource
              ? <Globe className="w-3 h-3 flex-shrink-0 text-blue-400" />
              : <FileText className={clsx('w-3 h-3 flex-shrink-0', extColors[ext ?? ''] ?? 'text-slate-400')} />}
            <p className="text-xs text-slate-200 font-medium truncate">{citation.fileName}</p>
            {citation.pageNumber && <span className="text-xs text-slate-500 flex-shrink-0">p.{citation.pageNumber}</span>}
          </div>
          {!isWebSource && (
            <div className="flex items-center gap-2 mt-1">
              <div className="flex-1 h-1 bg-[#1e293b] rounded-full overflow-hidden">
                <div className={clsx('h-1 rounded-full', barColor)} style={{ width: `${pct}%` }} />
              </div>
              <span className={clsx('text-[10px] font-bold flex-shrink-0', textColor)}>{pct}%</span>
            </div>
          )}
        </div>
        {expanded ? <ChevronUp className="w-3.5 h-3.5 text-slate-500 flex-shrink-0" /> : <ChevronDown className="w-3.5 h-3.5 text-slate-500 flex-shrink-0" />}
      </button>
      {webUrl && (
        <a
          href={webUrl}
          target="_blank"
          rel="noopener noreferrer"
          title={webUrl}
          className="block px-3 pb-2 text-[10px] leading-relaxed text-blue-400 hover:text-blue-300 underline underline-offset-2 break-all"
        >
          {webUrl}
        </a>
      )}
      {expanded && (
        <div className="px-3 pb-3 pt-0 border-t border-[#1e293b] animate-fade-in">
          <p className="text-xs text-slate-400 leading-relaxed mt-2">{citation.snippet}</p>
        </div>
      )}
    </div>
  );
};

/* ─── Message bubble ────────────────────────────────────────────── */
const MessageBubble: React.FC<{ message: ConversationMessage; exportFormat: DocumentExportFormat }> = ({ message, exportFormat }) => {
  const isUser = message.messageType === 'USER';
  const [showCitations, setShowCitations] = useState(false);
  const [copied, setCopied] = useState(false);
  const [showTime, setShowTime] = useState(false);

  const handleCopy = async () => {
    await navigator.clipboard.writeText(message.content);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
    toast.success('Copied to clipboard');
  };

  const handleDownload = async () => {
    try {
      await downloadDocument(message.content, exportFormat, getDocumentFilename(message.content, exportFormat));
      toast.success(`Document downloaded as ${exportFormat.toUpperCase()}`);
    } catch (error: unknown) {
      toast.error(error instanceof Error ? error.message : 'Failed to generate document');
    }
  };

  const timeStr = message.createdAt
    ? new Date(message.createdAt).toLocaleTimeString('en-US', { hour: '2-digit', minute: '2-digit' })
    : '';

  return (
    <div
      className={clsx('flex gap-3 group', isUser ? 'flex-row-reverse' : 'flex-row')}
      onMouseEnter={() => setShowTime(true)}
      onMouseLeave={() => setShowTime(false)}
    >
      {/* Avatar */}
      <div className={clsx(
        'flex-shrink-0 w-8 h-8 rounded-full flex items-center justify-center shadow-sm mt-0.5',
        isUser
          ? 'bg-blue-600 shadow-blue-500/30'
          : 'bg-gradient-to-br from-blue-500 to-blue-600 shadow-blue-500/30'
      )}>
        {isUser ? <User className="w-3.5 h-3.5 text-white" /> : <AiIcon className="w-5 h-5 text-white" />}
      </div>

      {/* Content */}
      <div className={clsx('max-w-[78%] min-w-0', isUser ? 'items-end' : 'items-start')}>
        <div className={clsx(
          'rounded-2xl px-4 py-3 text-sm',
          isUser
            ? 'bg-blue-600 text-white rounded-tr-sm shadow-sm shadow-blue-500/20'
            : 'bg-[#1e293b] border border-[#334155] rounded-tl-sm'
        )}>
          {isUser ? (
            <p className="text-white leading-relaxed whitespace-pre-wrap">{message.content}</p>
          ) : (
            <MarkdownContent content={message.content} isStreaming={message.isStreaming} />
          )}
        </div>

        {/* Footer: citations + actions */}
        <div className={clsx('flex items-center gap-2 mt-1.5', isUser ? 'justify-end' : 'justify-start')}>
          {/* Timestamp */}
          {timeStr && (
            <span className={clsx('text-xs text-slate-600 transition-opacity', showTime ? 'opacity-100' : 'opacity-0')}>
              {timeStr}
            </span>
          )}

          {!isUser && message.responseTimeMs !== undefined && message.responseTimeMs > 0 && (
            <span className="flex items-center gap-1 text-xs text-slate-600">
              <Zap className="w-2.5 h-2.5" />{message.responseTimeMs}ms
            </span>
          )}

          {/* Copy button (assistant only) */}
          {!isUser && !message.isStreaming && message.content && (
            <>
              <button
                onClick={handleCopy}
                className="opacity-100 sm:opacity-0 sm:group-hover:opacity-100 flex items-center gap-1 text-xs text-slate-500 hover:text-slate-300 transition-all cursor-pointer"
                title="Copy message"
                aria-label="Copy message"
              >
                {copied ? <Check className="w-3.5 h-3.5 text-green-400" /> : <Copy className="w-3.5 h-3.5" />}
              </button>
              <button
                onClick={handleDownload}
                className="opacity-100 sm:opacity-0 sm:group-hover:opacity-100 flex items-center gap-1 text-xs text-slate-500 hover:text-slate-300 transition-all cursor-pointer"
                title={`Download document as ${exportFormat.toUpperCase()}`}
                aria-label={`Download document as ${exportFormat.toUpperCase()}`}
              >
                <Download className="w-3.5 h-3.5" />
              </button>
            </>
          )}
        </div>

        {/* Citations */}
        {!isUser && (message.citations?.length ?? 0) > 0 && !message.isStreaming && (
          <div className="mt-2">
            <button
              onClick={() => setShowCitations(!showCitations)}
              className="flex items-center gap-1.5 text-xs text-blue-400 hover:text-blue-300 transition-colors cursor-pointer"
            >
              <FileText className="w-3.5 h-3.5" />
              {message.citations!.length} source{message.citations!.length > 1 ? 's' : ''}
              {showCitations ? <ChevronUp className="w-3.5 h-3.5" /> : <ChevronDown className="w-3.5 h-3.5" />}
            </button>
            {showCitations && (
              <div className="mt-2 space-y-1.5 animate-fade-in">
                {message.citations!.map((c, i) => (
                  <CitationCard key={i} citation={c} index={i} />
                ))}
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  );
};

/* ─── Main ChatView ──────────────────────────────────────────────── */
interface ChatViewProps {
  onUploadClick: (files: File[]) => void;
}

const ChatView: React.FC<ChatViewProps> = ({ onUploadClick }) => {
  const { selectedDocumentId, documents } = useDocumentStore();
  const {
    activeConversationId,
    chatResetKey,
    messages: allMessages,
    appendMessage,
    updateLastMessageContent,
    updateMessageMetadata,
    newChat,
  } = useConversationStore();

  const messages = allMessages[activeConversationId] || [];

  const [input, setInput] = useState('');
  const [isStreaming, setIsStreaming] = useState(false);
  const [showTemplates, setShowTemplates] = useState(true);
  const [selectedImages, setSelectedImages] = useState<File[]>([]);
  const [modelOptions, setModelOptions] = useState<ChatModelOptions | null>(null);
  const [selectedModel, setSelectedModel] = useState('');
  const [modelsLoading, setModelsLoading] = useState(true);

  const abortRef = useRef<AbortController | null>(null);
  const bottomRef = useRef<HTMLDivElement>(null);
  const chatContainerRef = useRef<HTMLDivElement>(null);
  const shouldAutoScrollRef = useRef(true);
  const inputRef = useRef<HTMLTextAreaElement>(null);
  const imageInputRef = useRef<HTMLInputElement>(null);

  const selectedDoc = documents.find((d) => d.id === selectedDocumentId);

  useEffect(() => {
    let active = true;
    chatApi.getModels()
      .then(({ data }) => {
        if (!active) return;
        setModelOptions(data);
        const savedModel = localStorage.getItem('chat-model');
        const initialModel = data.models.some((model) => model.id === savedModel)
          ? savedModel!
          : data.defaultModel;
        setSelectedModel(initialModel);
      })
      .catch((error: unknown) => {
        if (active) toast.error(error instanceof Error ? error.message : 'Failed to load chat models');
      })
      .finally(() => {
        if (active) setModelsLoading(false);
      });
    return () => { active = false; };
  }, []);

  useEffect(() => {
    if (selectedModel) localStorage.setItem('chat-model', selectedModel);
  }, [selectedModel]);

  useEffect(() => {
    setShowTemplates(true);
    setInput('');
    setSelectedImages([]);
  }, [chatResetKey]);

  const handleScroll = useCallback(() => {
    const el = chatContainerRef.current;
    if (!el) return;
    const distanceToBottom = el.scrollHeight - el.scrollTop - el.clientHeight;
    // Keep auto-scroll active if user is near bottom (<120px)
    shouldAutoScrollRef.current = distanceToBottom < 120;
  }, []);

  useEffect(() => {
    if (shouldAutoScrollRef.current) {
      bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
    }
  }, [messages.length, isStreaming]);

  /* ── Stream handler ── */
  const sendStreaming = useCallback(async (question: string, convId: string, images: File[] = []) => {
    const assistantMsgId = crypto.randomUUID();
    const startTime = Date.now();

    // Append empty streaming assistant bubble
    await appendMessage(convId, {
      id: assistantMsgId,
      messageType: 'ASSISTANT',
      content: '',
      createdAt: new Date().toISOString(),
      isStreaming: true,
    });

    setIsStreaming(true);

    const controller = new AbortController();
    abortRef.current = controller;

    try {
      const timeZone = Intl.DateTimeFormat().resolvedOptions().timeZone;
      const response = images.length
        ? await chatApi.streamImages(question, images, convId, timeZone, selectedModel, controller.signal)
        : await chatApi.stream(
            {
              question,
              documentId: selectedDocumentId ?? undefined,
              topK: 5,
              conversationId: convId,
              timeZone,
              model: selectedModel,
            },
            controller.signal
          );

      if (!response.ok) {
        let errorDetail = `HTTP ${response.status}`;
        try {
          const errData = await response.json();
          if (errData?.message) errorDetail = errData.message;
        } catch {
          // ignore JSON parsing errors
        }
        throw new Error(errorDetail);
      }
      if (!response.body) throw new Error('No response body');

      const reader = response.body.getReader();
      const decoder = new TextDecoder();
      let buffer = '';
      let accumulated = '';
      let citations: CitationDto[] = [];
      let streamEnded = false;
      let lastRenderTime = 0;
      const THROTTLE_MS = 35; // 35ms buffer to avoid excessive React renders on individual tokens

      const flushUpdate = (streaming: boolean) => {
        updateLastMessageContent(convId, assistantMsgId, accumulated, streaming);
        if (shouldAutoScrollRef.current) {
          bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
        }
      };

      const processEvent = (eventName: string, eventData: string) => {
        if (eventData.trim() === '[DONE]') {
          streamEnded = true;
        } else if (eventName === 'error') {
          throw new Error(eventData);
        } else if (eventName === 'citations') {
          citations = JSON.parse(eventData) as CitationDto[];
        } else {
          accumulated += eventData;
        }
      };

      const contentType = response.headers.get('content-type') || '';
      const isEventStream = contentType.includes('text/event-stream');

      while (!streamEnded) {
        const { done, value } = await reader.read();
        if (done) break;

        const textChunk = decoder.decode(value, { stream: true });

        if (isEventStream) {
          buffer += textChunk;
          // SSE events are separated by double newlines \n\n or \r\n\r\n
          const eventBlocks = buffer.split(/\r?\n\r?\n/);
          // The last piece is either incomplete or trailing after the delimiter
          buffer = eventBlocks.pop() || '';

          for (const block of eventBlocks) {
            if (!block) continue;

            const lines = block.split(/\r?\n/);
            const dataLines: string[] = [];
            let eventName = 'message';

            for (const line of lines) {
              if (line.startsWith('event:')) {
                eventName = line.slice(6).trim();
              }
              if (line.startsWith('data:')) {
                const data = line.slice(5);
                dataLines.push(data);
              }
            }

            if (dataLines.length > 0) {
              const eventData = dataLines.join('\n');
              processEvent(eventName, eventData);
              if (streamEnded) break;
            }
          }
        } else {
          if (textChunk.includes('[DONE]')) {
            accumulated += textChunk.replace('[DONE]', '');
            streamEnded = true;
          } else {
            accumulated += textChunk;
          }
        }

        const now = Date.now();
        if (now - lastRenderTime >= THROTTLE_MS || streamEnded) {
          lastRenderTime = now;
          flushUpdate(true);
        }
      }

      // Flush remaining SSE buffer if any
      if (!streamEnded && isEventStream && buffer.trim()) {
        const lines = buffer.split(/\r?\n/);
        const dataLines: string[] = [];
        let eventName = 'message';
        for (const line of lines) {
          if (line.startsWith('event:')) {
            eventName = line.slice(6).trim();
          }
          if (line.startsWith('data:')) {
            const data = line.slice(5);
            dataLines.push(data);
          }
        }
        if (dataLines.length > 0) {
          processEvent(eventName, dataLines.join('\n'));
        }
      }

      try {
        await reader.cancel();
      } catch {
        // Ignore reader cancellation error
      }

      const responseTimeMs = Date.now() - startTime;

      // Stream completed — IMMEDIATELY remove streaming state
      setIsStreaming(false);
      abortRef.current = null;
      updateLastMessageContent(convId, assistantMsgId, accumulated, false);
      if (shouldAutoScrollRef.current) {
        bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
      }

      if (citations.length) {
        await updateMessageMetadata(convId, assistantMsgId, {
          citations,
          responseTimeMs,
          isStreaming: false,
        });
      } else {
        await updateMessageMetadata(convId, assistantMsgId, {
          responseTimeMs,
          isStreaming: false,
        });
      }

    } catch (err: unknown) {
      if ((err as Error).name === 'AbortError') {
        updateLastMessageContent(convId, assistantMsgId, 'Response generation stopped.', false);
      } else {
        const msg = err instanceof Error ? err.message : 'Stream failed';
        if (!msg.toLowerCase().includes('usage limit exceeded')) {
          toast.error(msg);
        }
        updateLastMessageContent(convId, assistantMsgId, `❌ ${msg}`, false);
      }
    } finally {
      setIsStreaming(false);
      abortRef.current = null;
    }
  }, [selectedDocumentId, selectedModel, appendMessage, updateLastMessageContent, updateMessageMetadata]);

  /* ── Send dispatcher ── */
  const sendMessage = useCallback(async (question: string) => {
    if ((!question.trim() && selectedImages.length === 0) || isStreaming) return;
    setShowTemplates(false);

    const convId = activeConversationId || crypto.randomUUID();
    const messageText = question.trim() || 'Analyze these images';
    const userMsg: ConversationMessage = {
      id: crypto.randomUUID(),
      messageType: 'USER',
      content: selectedImages.length
        ? `${messageText}\n\n📷 ${selectedImages.map((file) => file.name).join(', ')}`
        : messageText,
      createdAt: new Date().toISOString(),
    };

    const imagesToSend = [...selectedImages];
    setInput('');
    setSelectedImages([]);
    if (inputRef.current) { inputRef.current.style.height = 'auto'; }

    await appendMessage(convId, userMsg);
    await sendStreaming(messageText, convId, imagesToSend);
    inputRef.current?.focus();
  }, [isStreaming, activeConversationId, selectedImages, appendMessage, sendStreaming]);

  const stopStream = () => {
    abortRef.current?.abort();
  };

  const isBusy = isStreaming;
  const charCount = input.length;
  const supportsImageAttachments = selectedModel === 'google/gemini-helium';

  return (
    <div className="flex h-full min-h-0 flex-col bg-[#0f172a]">
      {/* ── Messages area ── */}
      <div ref={chatContainerRef} onScroll={handleScroll} className="min-h-0 flex-1 overflow-y-auto px-3 sm:px-6 py-4 sm:py-6 space-y-5">
        {/* Welcome screen */}
        {messages.length === 0 && showTemplates && (
          <div className="animate-fade-in max-w-2xl mx-auto">
            {/* Template grid */}
            <div className="space-y-3">
              {PROMPT_TEMPLATES.map((cat) => (
                <div key={cat.category} className={clsx('rounded-2xl border bg-gradient-to-br p-4', cat.gradient, cat.border)}>
                  <div className="flex items-center gap-2 mb-3">
                    <span className="text-base">{cat.icon}</span>
                    <h3 className={clsx('text-xs font-bold uppercase tracking-wider', cat.accent)}>{cat.category}</h3>
                  </div>
                  <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
                    {cat.templates.map((t) => (
                      <button
                        key={t.label}
                        onClick={() => sendMessage(t.prompt)}
                        className="interactive-card text-left p-3 rounded-xl bg-white/[0.045] hover:bg-white/[0.085] border border-white/[0.08] hover:border-blue-400/25 text-xs text-slate-200 hover:text-white group cursor-pointer"
                      >
                        <span className="font-medium block mb-0.5">{t.label}</span>
                        <span className="text-slate-500 text-[10px] line-clamp-2 group-hover:text-slate-400 transition-colors">{t.prompt.slice(0, 55)}…</span>
                      </button>
                    ))}
                  </div>
                </div>
              ))}
            </div>
          </div>
        )}

        {/* Message list */}
        {messages.map((msg, index) => {
          const precedingUserMessage = messages.slice(0, index).reverse()
            .find((item) => item.messageType === 'USER');
          const exportFormat = precedingUserMessage
            ? detectDocumentExportFormat(precedingUserMessage.content) ?? 'md'
            : 'md';
          return <MessageBubble key={msg.id} message={msg} exportFormat={exportFormat} />;
        })}

        <div ref={bottomRef} />
      </div>

      {/* ── Input area ── */}
      <div className="chat-composer composer-shell relative z-10 px-3 sm:px-6 pt-3 sm:pt-4 border-t border-slate-800/80 flex-shrink-0 bg-[#0b1120]/95 backdrop-blur-xl">
        <input
          ref={imageInputRef}
          type="file"
          accept={supportsImageAttachments
            ? 'image/*,.pdf,.docx,.txt,.md,.csv,application/pdf,application/vnd.openxmlformats-officedocument.wordprocessingml.document,text/plain,text/markdown,text/csv'
            : '.pdf,.docx,.txt,.md,.csv,application/pdf,application/vnd.openxmlformats-officedocument.wordprocessingml.document,text/plain,text/markdown,text/csv'}
          multiple
          className="hidden"
          onChange={(event) => {
            const chosenFiles = Array.from(event.target.files || []);
            const images: File[] = [];
            const documents: File[] = [];
            const supportedDocumentExtensions = ['pdf', 'docx', 'txt', 'md', 'csv'];
            const supportedImageExtensions = ['png', 'jpg', 'jpeg', 'gif', 'webp', 'bmp', 'heic', 'heif'];

            chosenFiles.forEach((file) => {
              const extension = file.name.split('.').pop()?.toLowerCase() ?? '';
              if (file.type.startsWith('image/') || supportedImageExtensions.includes(extension)) {
                images.push(file);
              } else if (supportedDocumentExtensions.includes(extension)) {
                documents.push(file);
              }
            });
            const unsupportedCount = chosenFiles.length - images.length - documents.length;

            if (images.length > 0 && !supportsImageAttachments) {
              toast.error('Image attachments are only available with Gemini Helium');
            } else {
              setSelectedImages((current) => [...current, ...images]);
            }
            if (documents.length > 0) onUploadClick(documents);
            if (unsupportedCount > 0) toast.error('Unsupported files were skipped');
            event.target.value = '';
          }}
        />

        {selectedImages.length > 0 && (
          <div className="mb-2 flex flex-wrap gap-2">
            {selectedImages.map((file, index) => (
              <div key={`${file.name}-${index}`} className="flex items-center gap-2 rounded-lg border border-blue-500/20 bg-blue-500/10 px-2 py-1">
                <ImageIcon className="h-3.5 w-3.5 text-blue-400" />
                <span className="max-w-40 truncate text-xs text-slate-300">{file.name}</span>
                <button
                  type="button"
                  onClick={() => setSelectedImages((current) => current.filter((_, i) => i !== index))}
                  className="text-slate-500 hover:text-slate-300"
                  aria-label={`Remove ${file.name}`}
                >
                  <X className="h-3.5 w-3.5" />
                </button>
              </div>
            ))}
          </div>
        )}

        {/* Streaming status */}
        {isStreaming && (
          <div className="flex items-center gap-2 mb-2">
            <div className="flex gap-0.5">
              <div className="w-1.5 h-1.5 rounded-full bg-emerald-400 animate-bounce" style={{ animationDelay: '0ms' }} />
              <div className="w-1.5 h-1.5 rounded-full bg-emerald-400 animate-bounce" style={{ animationDelay: '100ms' }} />
              <div className="w-1.5 h-1.5 rounded-full bg-emerald-400 animate-bounce" style={{ animationDelay: '200ms' }} />
            </div>
            <span className="text-xs text-emerald-400 font-medium">AI is responding…</span>
          </div>
        )}

        <div className={clsx(
          'composer-input flex gap-3 items-end bg-[#1e293b] border rounded-2xl px-4 py-3 transition-all',
          isBusy ? 'border-[#334155]' : 'border-[#334155] focus-within:border-blue-500/50'
        )}>
          <button
            onClick={() => imageInputRef.current?.click()}
            disabled={isBusy}
            className="flex-shrink-0 mb-0.5 p-2 text-slate-400 hover:text-blue-300 hover:bg-blue-500/10 border border-transparent hover:border-blue-500/20 rounded-xl transition-all cursor-pointer"
            aria-label={supportsImageAttachments ? 'Attach documents or images' : 'Attach documents'}
            title={supportsImageAttachments ? 'Attach documents or images' : 'Attach documents'}
          >
            <Upload className="w-4 h-4" />
          </button>

          <textarea
            ref={inputRef}
            value={input}
            onChange={(e) => setInput(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); sendMessage(input); }
            }}
            placeholder={
              isBusy ? 'Waiting for response…' :
              selectedDoc ? `Ask about "${selectedDoc.filename}"…` :
              selectedImages.length ? 'Ask about the attached images…' :
              'Ask anything or request a document…'
            }
            rows={1}
            disabled={isBusy}
            className="flex-1 bg-transparent text-sm text-white placeholder-slate-500 resize-none outline-none leading-relaxed disabled:opacity-60"
            style={{ minHeight: '24px', maxHeight: '144px' }}
            onInput={(e) => {
              const t = e.currentTarget;
              t.style.height = 'auto';
              t.style.height = `${Math.min(t.scrollHeight, 144)}px`;
            }}
          />

          {/* Stop / Send button */}
          {isStreaming ? (
            <button
              onClick={stopStream}
              className="flex-shrink-0 p-2 bg-red-500/20 hover:bg-red-500/30 border border-red-500/30 text-red-400 rounded-xl transition-colors cursor-pointer"
              title="Stop generation"
            >
              <Square className="w-4 h-4" />
            </button>
          ) : (
            <button
              onClick={() => sendMessage(input)}
              disabled={(!input.trim() && selectedImages.length === 0) || isBusy}
              className="flex-shrink-0 p-2 bg-blue-600 hover:bg-blue-500 disabled:opacity-40 disabled:cursor-not-allowed text-white rounded-xl transition-all shadow-sm shadow-blue-500/25 cursor-pointer"
            >
              <Send className="w-4 h-4" />
            </button>
          )}
        </div>

        {/* Footer hint */}
        <div className="flex items-center justify-between mt-2 px-1">
          <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
            <label className="flex items-center gap-1.5 text-[11px] text-slate-500">
              <Sparkles className="h-3.5 w-3.5 text-blue-400" />
              <span className="sr-only">Chat model</span>
              <select
                aria-label="Chat model"
                value={selectedModel}
                onChange={(event) => {
                  const nextModel = event.target.value;
                  setSelectedModel(nextModel);
                  if (nextModel !== 'google/gemini-helium' && selectedImages.length > 0) {
                    setSelectedImages([]);
                    toast('Image attachments were removed because the selected model does not support images');
                  }
                }}
                disabled={isBusy || modelsLoading || !modelOptions?.models.length}
                className="max-w-48 cursor-pointer rounded-md border border-slate-700 bg-[#111827] px-2 py-1 text-[11px] text-slate-300 outline-none hover:border-blue-500/50 disabled:cursor-not-allowed disabled:opacity-60"
              >
                {modelsLoading && <option value="">Loading models…</option>}
                {!modelsLoading && !modelOptions?.models.length && <option value="">Models unavailable</option>}
                {modelOptions?.models.map((model) => (
                  <option key={model.id} value={model.id}>{model.name}</option>
                ))}
              </select>
            </label>
            <p className="text-[11px] text-slate-600">Enter to send · Shift+Enter for new line</p>
          </div>
          <div className="flex items-center gap-2">
            {charCount > 0 && (
              <span className={clsx('text-[11px]', charCount > 1000 ? 'text-amber-500' : 'text-slate-600')}>
                {charCount}
              </span>
            )}
            {messages.length > 0 && (
              <span className="text-[11px] text-slate-600">{messages.length} msgs</span>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};

export default ChatView;
