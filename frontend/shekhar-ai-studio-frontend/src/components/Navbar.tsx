import React, { useState, useRef, useEffect } from 'react';
import {
  Bot, PanelLeft, FileText, ChevronRight, MessageSquare, Search, Layers, ChartNoAxesCombined,
  MessageSquarePlus,
  LogOut, Shield, ChevronDown
} from 'lucide-react';
import { useNavigate } from 'react-router-dom';
import { useDocumentStore } from '../store/documentStore';
import { useAuthStore } from '../store/authStore';
import { clsx } from 'clsx';
import { authEnabled } from '../config/auth';
import { useConversationStore } from '../store/conversationStore';

interface NavbarProps {}

const Navbar: React.FC<NavbarProps> = () => {
  const { activeTab, setActiveTab, isSidebarOpen, setIsSidebarOpen, documents, selectedDocumentId } = useDocumentStore();
  const { newChat } = useConversationStore();
  const { user, logout } = useAuthStore();
  const navigate = useNavigate();

  const [isMenuOpen, setIsMenuOpen] = useState(false);
  const menuRef = useRef<HTMLDivElement>(null);

  const selectedDoc = documents.find((d) => d.id === selectedDocumentId);

  useEffect(() => {
    const handleClickOutside = (event: MouseEvent) => {
      if (menuRef.current && !menuRef.current.contains(event.target as Node)) {
        setIsMenuOpen(false);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, []);

  const handleLogout = () => {
    logout();
    navigate('/login', { replace: true });
  };

  const getInitials = (name?: string) => {
    if (!name) return 'U';
    return name.slice(0, 2).toUpperCase();
  };

  const tabs: { id: 'chat' | 'search' | 'chunks' | 'metrics'; label: string; icon: React.FC<{ className?: string }> }[] = [
    { id: 'chat', label: 'Chat', icon: MessageSquare },
    { id: 'search', label: 'Search', icon: Search },
    { id: 'chunks', label: 'Chunks', icon: Layers },
    { id: 'metrics', label: 'Metrics', icon: ChartNoAxesCombined },
  ];

  return (
    <header className="glass-header relative flex items-center h-14 px-2 sm:px-4 gap-1 sm:gap-2 border-b border-slate-800/80 flex-shrink-0 z-20">
      {/* Left: sidebar toggle */}
      <div className="flex items-center flex-shrink-0">
        <button
          onClick={() => setIsSidebarOpen(!isSidebarOpen)}
          aria-label={isSidebarOpen ? 'Close sidebar' : 'Open sidebar'}
          className="p-1.5 hover:bg-[#1e293b] rounded-lg transition-colors group cursor-pointer"
          title="Toggle sidebar"
        >
          <PanelLeft className={clsx('w-4 h-4 transition-colors', isSidebarOpen ? 'text-slate-400' : 'text-blue-400')} />
        </button>
      </div>

      <div className="flex min-w-0 ml-1 items-center">
        <button
          type="button"
          onClick={() => setActiveTab('chat')}
          aria-label="Go to chat"
          className="group flex items-center gap-2 rounded-lg focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500"
        >
          <span className="flex h-7 w-7 items-center justify-center rounded-lg bg-gradient-to-br from-blue-500 to-blue-600 shadow-sm shadow-blue-500/30 transition-transform group-hover:scale-105">
            <Bot className="h-4 w-4 text-white" />
          </span>
          <span className="whitespace-nowrap text-sm font-semibold text-white transition-colors group-hover:text-blue-100">
            Shekhar AI
          </span>
        </button>
      </div>

      <div className="flex-1" />

      {/* Right: workspace controls and account */}
      <div className="flex items-center gap-1.5 sm:gap-2 justify-end w-auto min-w-0 flex-shrink-0">
        <div className="flex items-center gap-0.5 sm:gap-1 bg-slate-950/70 border border-slate-700/80 rounded-xl p-1 shadow-inner shadow-black/10">
          <button
            onClick={() => {
              newChat();
              setActiveTab('chat');
              if (window.matchMedia('(max-width: 767px)').matches) setIsSidebarOpen(false);
            }}
            aria-label="Start a new chat"
            title="New chat"
            className="flex items-center justify-center w-8 h-8 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800/80 transition-all cursor-pointer active:scale-95"
          >
            <MessageSquarePlus className="w-4 h-4" />
          </button>

          <div className="mx-0.5 h-5 w-px bg-slate-700/80" />

          <nav role="tablist" aria-label="Workspace views" className="flex items-center gap-0.5">
            {tabs.map(({ id, label, icon: Icon }) => (
              <button
                key={id}
                role="tab"
                aria-selected={activeTab === id}
                onClick={() => {
                  setActiveTab(id);
                  if (window.matchMedia('(max-width: 767px)').matches) setIsSidebarOpen(false);
                }}
                className={clsx(
                  'flex items-center gap-1.5 px-2 sm:px-2.5 py-1.5 rounded-lg text-xs sm:text-sm font-medium transition-all duration-200 cursor-pointer active:scale-[0.96]',
                  activeTab === id
                    ? 'bg-gradient-to-r from-blue-600 to-blue-500 text-white shadow-lg shadow-blue-600/20'
                    : 'text-slate-400 hover:text-white hover:bg-slate-800/80'
                )}
              >
                <Icon className="w-3.5 h-3.5" />
                <span className="hidden sm:inline">{label}</span>
              </button>
            ))}
          </nav>

          <div className="mx-0.5 h-5 w-px bg-slate-700/80" />

        </div>

        {selectedDoc && (
          <div className="hidden lg:flex items-center gap-1.5 bg-[#1e293b] border border-[#334155] px-2.5 py-1.5 rounded-lg max-w-[150px]">
            <FileText className="w-3 h-3 text-blue-400 flex-shrink-0" />
            <span className="text-xs text-slate-300 truncate">{selectedDoc.filename}</span>
            <ChevronRight className="w-3 h-3 text-slate-500 flex-shrink-0" />
          </div>
        )}

        {authEnabled && (
          <div className="relative" ref={menuRef}>
            <button
              onClick={() => setIsMenuOpen(!isMenuOpen)}
              aria-label="Open account menu"
              className="flex items-center gap-2 p-1 pl-1.5 pr-2 bg-[#1e293b] hover:bg-[#283548] border border-[#334155] rounded-xl transition-all cursor-pointer group"
            >
              <div className="w-6 h-6 rounded-lg bg-gradient-to-br from-blue-500 to-blue-600 flex items-center justify-center text-[10px] font-bold text-white shadow-sm">
                {getInitials(user?.username)}
              </div>
              <span className="text-xs text-slate-200 font-medium max-w-[90px] truncate hidden md:block">
                {user?.username || 'User'}
              </span>
              <ChevronDown className={clsx('w-3 h-3 text-slate-400 transition-transform duration-150', isMenuOpen && 'rotate-180')} />
            </button>

            {isMenuOpen && (
              <div className="absolute right-0 mt-2 w-56 bg-[#1e293b] border border-[#334155] rounded-2xl shadow-xl shadow-black/40 py-2 z-50 animate-fade-in">
                <div className="px-4 py-2.5 border-b border-[#334155]/60">
                  <div className="flex items-center justify-between mb-1">
                    <p className="text-xs font-bold text-white truncate">{user?.username}</p>
                    {user?.role && (
                      <span className="text-[9px] uppercase font-bold tracking-wider px-1.5 py-0.5 rounded bg-blue-500/20 text-blue-400 border border-blue-500/30 flex items-center gap-1">
                        <Shield className="w-2.5 h-2.5" />
                        {user.role}
                      </span>
                    )}
                  </div>
                  <p className="text-[11px] text-slate-400 truncate">{user?.email}</p>
                </div>

                <div className="px-2 pt-1.5">
                  <button
                    onClick={handleLogout}
                    className="w-full flex items-center gap-2 px-3 py-2 text-xs font-medium text-red-400 hover:text-red-300 hover:bg-red-500/10 rounded-xl transition-colors cursor-pointer"
                  >
                    <LogOut className="w-3.5 h-3.5" />
                    <span>Logout</span>
                  </button>
                </div>
              </div>
            )}
          </div>
        )}
      </div>
    </header>
  );
};

export default Navbar;
