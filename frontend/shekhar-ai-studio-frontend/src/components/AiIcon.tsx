import React from 'react';

interface AiIconProps {
  className?: string;
}

const AiIcon: React.FC<AiIconProps> = ({ className = 'h-4 w-4' }) => (
  <svg
    className={className}
    viewBox="0 0 32 32"
    fill="none"
    xmlns="http://www.w3.org/2000/svg"
    aria-hidden="true"
  >
    <rect x="5" y="8" width="22" height="18" rx="7" fill="currentColor" />
    <rect x="8.5" y="11.5" width="15" height="11" rx="4.5" fill="#0F172A" fillOpacity="0.22" />
    <path d="M16 8V5" stroke="currentColor" strokeWidth="2" strokeLinecap="round" />
    <circle cx="16" cy="4" r="2" fill="currentColor" />
    <circle cx="12" cy="17" r="1.5" fill="white" />
    <circle cx="20" cy="17" r="1.5" fill="white" />
    <path d="M13 21C14.2 21.9 17.8 21.9 19 21" stroke="white" strokeWidth="1.5" strokeLinecap="round" />
    <circle cx="3.5" cy="16" r="1.5" fill="currentColor" />
    <circle cx="28.5" cy="16" r="1.5" fill="currentColor" />
  </svg>
);

export default AiIcon;
