import React, { useState, useEffect } from 'react';
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { Toaster } from 'react-hot-toast';
import { FileText, MessageSquare, PanelLeftClose, PanelLeftOpen } from 'lucide-react';
import { useDocumentStore } from './store/documentStore';
import { useConversationStore } from './store/conversationStore';
import { useAuthStore } from './store/authStore';
import { authEnabled } from './config/auth';
import Navbar from './components/Navbar';
import Sidebar from './components/Sidebar';
import ChatView from './components/ChatView';
import SearchView from './components/SearchView';
import ChunksView from './components/ChunksView';
import MetricsView from './components/MetricsView';
import UploadDialog from './components/UploadDialog';
import ProtectedRoute from './components/ProtectedRoute';
import { ErrorBoundary } from './components/ErrorBoundary';
import Login from './pages/Login';
import Register from './pages/Register';

const Dashboard: React.FC = () => {
  const {
    activeTab,
    setActiveTab,
    documents,
    isLoadingDocuments,
    fetchDocuments,
    isSidebarOpen,
    setIsSidebarOpen,
    toggleSidebar,
    setSidebarTab,
    sidebarTab,
  } = useDocumentStore();
  const {
    conversations,
    isLoadingChats,
    loadChats,
  } = useConversationStore();
  const token = useAuthStore((state) => state.token);
  const user = useAuthStore((state) => state.user);
  const isGuest = useAuthStore((state) => state.isGuest);
  const [isUploadOpen, setIsUploadOpen] = useState(false);
  const [uploadFiles, setUploadFiles] = useState<File[]>([]);

  const openUploadDialog = (files: File[] = []) => {
    setUploadFiles(files);
    setIsUploadOpen(true);
  };

  const closeUploadDialog = () => {
    setIsUploadOpen(false);
    setUploadFiles([]);
  };

  useEffect(() => {
    if (user && (!authEnabled || token || isGuest)) {
      fetchDocuments();
      loadChats();
    }
  }, [token, user, isGuest, fetchDocuments, loadChats]);

  useEffect(() => {
    const mobileViewport = window.matchMedia('(max-width: 767px)');
    const syncSidebar = () => setIsSidebarOpen(!mobileViewport.matches);
    syncSidebar();
    mobileViewport.addEventListener('change', syncSidebar);
    return () => mobileViewport.removeEventListener('change', syncSidebar);
  }, [setIsSidebarOpen]);

  return (
    <div className="app-shell flex flex-col overflow-hidden">
      <Navbar />

      <div className="flex min-h-0 flex-1 flex-col overflow-hidden">
        <section
          aria-label="Sidebar views"
          className="flex flex-shrink-0 items-center justify-between gap-2 border-b border-slate-800/80 bg-slate-950/35 px-3 py-2 sm:px-6"
        >
          <button
            type="button"
            onClick={toggleSidebar}
            aria-label={isSidebarOpen ? 'Close sidebar' : 'Open sidebar'}
            title={isSidebarOpen ? 'Close sidebar' : 'Open sidebar'}
            className="flex h-10 w-10 flex-shrink-0 items-center justify-center rounded-xl border border-slate-800 bg-slate-900/70 text-slate-400 transition-colors hover:border-blue-500/50 hover:bg-slate-900 hover:text-blue-400 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500"
          >
            {isSidebarOpen
              ? <PanelLeftClose className="h-4 w-4" />
              : <PanelLeftOpen className="h-4 w-4" />}
          </button>
          <div className="flex min-w-0 items-center gap-0.5 rounded-xl border border-slate-700/80 bg-slate-950/70 p-1 shadow-inner shadow-black/10">
            <div role="tablist" aria-label="Sidebar views" className="flex items-center gap-0.5">
            <button
              type="button"
              onClick={() => {
                setActiveTab('chat');
                setSidebarTab('chats');
                setIsSidebarOpen(true);
              }}
              role="tab"
              aria-label={`Active chats, ${isLoadingChats ? 'loading' : conversations.length}`}
              aria-selected={isSidebarOpen && sidebarTab === 'chats'}
              className={`flex items-center gap-1.5 rounded-lg px-2 sm:px-2.5 py-1.5 text-xs sm:text-sm font-medium transition-all cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 ${
                isSidebarOpen && sidebarTab === 'chats'
                  ? 'bg-gradient-to-r from-blue-600 to-blue-500 text-white shadow-lg shadow-blue-600/20'
                  : 'text-slate-400 hover:text-white hover:bg-slate-800/80'
              }`}
            >
              <MessageSquare className="h-3.5 w-3.5 flex-shrink-0" />
              <span className="hidden sm:inline">Active Chats</span>
              <span className="text-[10px] font-mono opacity-80" aria-live="polite">
                {isLoadingChats ? '—' : conversations.length}
              </span>
            </button>

            <button
              type="button"
              onClick={() => {
                setActiveTab('chat');
                setSidebarTab('documents');
                setIsSidebarOpen(true);
              }}
              role="tab"
              aria-label={`Documents, ${isLoadingDocuments ? 'loading' : documents.length}`}
              aria-selected={isSidebarOpen && sidebarTab === 'documents'}
              className={`flex items-center gap-1.5 rounded-lg px-2 sm:px-2.5 py-1.5 text-xs sm:text-sm font-medium transition-all cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 ${
                isSidebarOpen && sidebarTab === 'documents'
                  ? 'bg-gradient-to-r from-blue-600 to-blue-500 text-white shadow-lg shadow-blue-600/20'
                  : 'text-slate-400 hover:text-white hover:bg-slate-800/80'
              }`}
            >
              <FileText className="h-3.5 w-3.5 flex-shrink-0" />
              <span className="hidden sm:inline">Documents</span>
              <span className="text-[10px] font-mono opacity-80" aria-live="polite">
                {isLoadingDocuments ? '—' : documents.length}
              </span>
            </button>
            </div>
          </div>
        </section>

        <div className="flex min-h-0 flex-1 overflow-hidden">
          <Sidebar onUploadClick={() => setIsUploadOpen(true)} />

          {/* Main content */}
          <main id="workspace-content" role="tabpanel" className="min-h-0 min-w-0 flex-1 overflow-hidden">
            {activeTab === 'chat' && (
              <ChatView onUploadClick={openUploadDialog} />
            )}
            {activeTab === 'search' && <SearchView />}
            {activeTab === 'chunks' && <ChunksView />}
            {activeTab === 'metrics' && <MetricsView />}
          </main>
        </div>
      </div>

      <UploadDialog isOpen={isUploadOpen} onClose={closeUploadDialog} initialFiles={uploadFiles} />
    </div>
  );
};

const App: React.FC = () => {
  return (
    <ErrorBoundary>
      <BrowserRouter>
        <Routes>
          {authEnabled ? (
            <>
              <Route path="/login" element={<Login />} />
              <Route path="/register" element={<Register />} />
              <Route element={<ProtectedRoute />}>
                <Route path="/" element={<Dashboard />} />
                <Route path="/*" element={<Navigate to="/" replace />} />
              </Route>
            </>
          ) : (
            <Route path="/*" element={<Dashboard />} />
          )}
        </Routes>

      <Toaster
        position="bottom-right"
        toastOptions={{
          style: {
            background: '#1e293b',
            color: '#f1f5f9',
            border: '1px solid #334155',
            borderRadius: '12px',
            fontSize: '14px',
          },
          success: {
            iconTheme: { primary: '#22c55e', secondary: '#1e293b' },
          },
          error: {
            iconTheme: { primary: '#ef4444', secondary: '#1e293b' },
          },
        }}
      />
    </BrowserRouter>
  </ErrorBoundary>
  );
};

export default App;
