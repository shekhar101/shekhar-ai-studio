import React, { type ReactNode } from 'react';
import {
  ArrowUpRight,
  Brain,
  FileText,
  MessageSquareText,
  Search,
  ShieldCheck,
  Sparkles,
} from 'lucide-react';
import { motion } from 'framer-motion';
import { Link } from 'react-router-dom';

interface AuthLayoutProps {
  title: string;
  description: ReactNode;
  children: ReactNode;
}

const AuthLayout: React.FC<AuthLayoutProps> = ({ title, description, children }) => (
  <main className="relative min-h-dvh overflow-hidden bg-[#080d19] text-slate-100">
    <div className="pointer-events-none absolute -left-48 -top-48 h-[34rem] w-[34rem] rounded-full bg-blue-600/15 blur-[140px]" />
    <div className="pointer-events-none absolute -bottom-64 right-0 h-[32rem] w-[32rem] rounded-full bg-cyan-500/10 blur-[150px]" />
    <div className="relative mx-auto flex min-h-dvh max-w-7xl flex-col gap-6 px-4 py-5 sm:gap-10 sm:px-8 sm:py-6 lg:flex-row lg:items-center lg:gap-16 lg:px-12 lg:py-10">
      <section className="flex flex-1 flex-col justify-between">
        <Link to="/" className="flex w-fit items-center gap-3 rounded-xl focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-400">
          <motion.span
            whileHover={{ scale: 1.1, rotate: 8 }}
            whileFocus={{ scale: 1.1, rotate: -8 }}
            whileTap={{ scale: 0.92, rotate: -8 }}
            transition={{ type: 'spring', stiffness: 380, damping: 14 }}
            className="flex h-11 w-11 items-center justify-center rounded-2xl bg-gradient-to-br from-blue-400 to-blue-700 shadow-lg shadow-blue-600/25 ring-1 ring-white/15"
          >
            <Brain className="h-6 w-6 text-white" />
          </motion.span>
          <span>
            <span className="flex items-center gap-2 text-base font-semibold tracking-tight text-white">
              Shekhar AI Studio
              <span className="rounded-full border border-blue-400/20 bg-blue-400/10 px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-blue-300">AI</span>
            </span>
            <span className="mt-0.5 block text-xs text-slate-400">Intelligent Document Assistant</span>
          </span>
        </Link>

        <div className="my-6 max-w-xl sm:my-8 lg:my-14">
          <div className="mb-5 inline-flex items-center gap-2 rounded-full border border-blue-400/20 bg-blue-400/[0.07] px-3 py-1.5 text-xs font-medium text-blue-200">
            <Sparkles className="h-3.5 w-3.5" />
            Your documents, made intelligent
          </div>
          <h1 className="max-w-lg text-2xl font-semibold leading-tight tracking-tight text-white sm:text-4xl lg:text-5xl">
            Get more from
            <span className="block bg-gradient-to-r from-blue-300 via-sky-300 to-cyan-200 bg-clip-text text-transparent">everything you know.</span>
          </h1>
          <p className="mt-3 hidden max-w-md text-sm leading-6 text-slate-400 sm:mt-4 sm:block sm:text-base sm:leading-7">
            Bring your documents together and ask questions in plain language. Find the answers that matter, faster.
          </p>

          <div className="relative mt-8 hidden max-w-md sm:block">
            <div className="absolute -inset-4 rounded-[2rem] bg-gradient-to-br from-blue-500/10 via-transparent to-cyan-400/10 blur-xl" />
            <motion.div
              whileHover={{ y: -4 }}
              transition={{ type: 'spring', stiffness: 300, damping: 24 }}
              className="relative rounded-2xl border border-white/[0.09] bg-slate-900/70 p-5 shadow-2xl shadow-black/20 backdrop-blur-xl"
            >
              <div className="flex items-center gap-2 border-b border-white/[0.07] pb-4">
                <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-blue-500/15 text-blue-300"><FileText className="h-4 w-4" /></span>
                <div>
                  <p className="text-xs font-medium text-slate-200">Project notes.pdf</p>
                  <p className="mt-0.5 text-[10px] text-slate-500">Ready to explore</p>
                </div>
                <span className="ml-auto flex items-center gap-1.5 rounded-full bg-emerald-400/10 px-2 py-1 text-[10px] text-emerald-300">
                  <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" /> Indexed
                </span>
              </div>
              <div className="mt-4 flex items-start gap-2.5">
                <span className="mt-0.5 flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-slate-800 text-slate-400"><MessageSquareText className="h-3.5 w-3.5" /></span>
                <p className="rounded-xl rounded-tl-sm border border-white/[0.06] bg-white/[0.03] px-3 py-2.5 text-xs leading-5 text-slate-300">
                  What are the key takeaways from my notes?
                </p>
              </div>
              <div className="mt-3 flex items-start gap-2.5">
                <span className="mt-0.5 flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-blue-500/15 text-blue-300"><Sparkles className="h-3.5 w-3.5" /></span>
                <div className="min-w-0 flex-1">
                  <p className="text-xs leading-5 text-slate-300">Here are the main ideas I found in your document:</p>
                  <div className="mt-2 space-y-1.5">
                    <div className="h-1.5 w-[92%] rounded-full bg-slate-700/80" />
                    <div className="h-1.5 w-[76%] rounded-full bg-slate-700/60" />
                  </div>
                  <div className="mt-3 inline-flex items-center gap-1.5 text-[10px] text-blue-300"><Search className="h-3 w-3" /> Grounded in your sources</div>
                </div>
              </div>
              <ArrowUpRight className="absolute right-5 top-5 h-4 w-4 text-slate-600" />
            </motion.div>
          </div>
        </div>

        <div className="hidden items-center gap-2 text-xs text-slate-500 lg:flex">
          <ShieldCheck className="h-4 w-4 text-slate-400" />
          Your workspace is private and secure
        </div>
      </section>

      <section className="flex w-full flex-1 items-center justify-center lg:max-w-[470px]">
        <motion.div
          initial={{ opacity: 0, y: 12 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.3 }}
          className="w-full rounded-2xl border border-white/[0.09] bg-slate-900/75 p-5 shadow-2xl shadow-black/30 backdrop-blur-xl sm:rounded-3xl sm:p-9"
        >
          <div className="mb-6 sm:mb-7">
            <h2 className="text-2xl font-semibold tracking-tight text-white">{title}</h2>
            <div className="mt-2 text-sm leading-6 text-slate-400">{description}</div>
          </div>
          {children}
        </motion.div>
      </section>
    </div>
  </main>
);

export default AuthLayout;
