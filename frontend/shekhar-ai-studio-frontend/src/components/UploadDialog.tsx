import React, { useCallback, useEffect, useRef } from 'react';
import axios from 'axios';
import { useDropzone } from 'react-dropzone';
import { Loader2, Upload, X } from 'lucide-react';
import { documentApi } from '../services/api';
import { useDocumentStore } from '../store/documentStore';
import toast from 'react-hot-toast';

interface UploadDialogProps {
  isOpen: boolean;
  onClose: () => void;
  onUploadQueued: (documentId: string) => void;
  initialFiles?: File[];
}

const ACCEPTED_TYPES: Record<string, string[]> = {
  'application/pdf': ['.pdf'],
  'application/vnd.openxmlformats-officedocument.wordprocessingml.document': ['.docx'],
  'text/plain': ['.txt'],
  'text/markdown': ['.md'],
  'text/csv': ['.csv'],
};
const MAX_FILE_SIZE_BYTES = 5 * 1024 * 1024;

function getErrorMessage(error: unknown): string {
  if (axios.isAxiosError<{ message?: string }>(error)) {
    return error.response?.data?.message ?? error.message;
  }
  return error instanceof Error ? error.message : 'Upload failed';
}

const UploadDialog: React.FC<UploadDialogProps> = ({ isOpen, onClose, onUploadQueued, initialFiles }) => {
  const uploadStarted = useRef(false);
  const { fetchDocuments } = useDocumentStore();

  const uploadFile = useCallback(async (file: File) => {
    if (file.size > MAX_FILE_SIZE_BYTES) {
      toast.error('File must be 5 MB or smaller');
      onClose();
      return;
    }

    const progressToastId = `upload-${crypto.randomUUID()}`;
    const controller = new AbortController();
    const showProgress = (progress: number, indexing = false) => {
      const percentage = Math.min(100, Math.max(0, progress));
      toast.custom(
        () => (
          <div className="w-[min(24rem,calc(100vw-2rem))] rounded-xl border border-slate-700 bg-slate-900 p-4 text-white shadow-xl" role="status" aria-live="polite">
            <div className="flex items-center gap-2">
              {indexing
                ? <Loader2 className="h-4 w-4 animate-spin text-blue-400" />
                : <Upload className="h-4 w-4 text-blue-400" />}
              <span className="flex-1 truncate text-sm font-medium">
                {indexing ? 'Indexing document' : 'Uploading document'}
              </span>
              <span className="text-xs text-slate-400">{indexing ? '' : `${percentage}%`}</span>
              {!indexing && (
                <button
                  type="button"
                  onClick={() => controller.abort()}
                  className="rounded p-1 text-slate-400 transition hover:bg-slate-700 hover:text-white"
                  aria-label="Cancel upload"
                  title="Cancel upload"
                >
                  <X className="h-4 w-4" />
                </button>
              )}
            </div>
            <p className="mt-1 truncate text-xs text-slate-400" title={file.name}>{file.name}</p>
            <div className="mt-3 h-1.5 w-full overflow-hidden rounded-full bg-slate-700">
              <div
                className="h-full rounded-full bg-blue-500 transition-[width] duration-200"
                style={{ width: `${percentage}%` }}
              />
            </div>
            <p className="mt-1 text-right text-xs text-slate-400">
              {indexing ? 'Upload complete; indexing…' : `${percentage}% uploaded`}
            </p>
          </div>
        ),
        { id: progressToastId, duration: Infinity }
      );
    };

    showProgress(0);
    let response;
    try {
      response = await documentApi.upload(file, (percentage) => {
        showProgress(percentage, percentage >= 100);
      }, controller.signal);
    } catch (error: unknown) {
      toast.dismiss(progressToastId);
      if (controller.signal.aborted) {
        toast('Upload cancelled');
        onClose();
        return;
      }
      toast.error(getErrorMessage(error));
      onClose();
      return;
    }

    toast.dismiss(progressToastId);
    toast.success(response.data.status === 'INDEXED'
      ? `${response.data.fileName || file.name} uploaded and indexed`
      : `${response.data.fileName || file.name} uploaded; indexing continues in the background`);
    if (response.data.status !== 'INDEXED') onUploadQueued(response.data.id);
    void fetchDocuments();
    onClose();
  }, [fetchDocuments, onClose, onUploadQueued]);

  const onDrop = useCallback((accepted: File[]) => {
    const [file] = accepted;
    if (file) {
      void uploadFile(file);
    }
  }, [uploadFile]);

  const { getInputProps, open } = useDropzone({
    onDrop,
    accept: ACCEPTED_TYPES,
    multiple: false,
    maxFiles: 1,
    maxSize: MAX_FILE_SIZE_BYTES,
    onDropRejected: (rejections) => {
      const code = rejections[0]?.errors[0]?.code;
      toast.error(
        code === 'file-too-large'
          ? 'File must be 5 MB or smaller'
          : code === 'too-many-files'
            ? 'Only one file can be uploaded at a time'
            : 'File type is not supported'
      );
      onClose();
    },
    onFileDialogCancel: onClose,
  });

  useEffect(() => {
    if (!isOpen) {
      uploadStarted.current = false;
      return;
    }
    if (uploadStarted.current) return;
    uploadStarted.current = true;

    if (initialFiles?.length) {
      if (initialFiles.length > 1) {
        toast.error('Only one file can be uploaded at a time');
        onClose();
        return;
      }
      const [file] = initialFiles;
      if (file) {
        void uploadFile(file);
      }
      return;
    }

    open();
  }, [initialFiles, isOpen, onClose, open, uploadFile]);

  return <input {...getInputProps()} />;
};

export default UploadDialog;
