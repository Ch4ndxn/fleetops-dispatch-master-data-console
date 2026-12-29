import React, { useEffect, useState } from 'react';
import { Download, MessageCircle, Copy, Check, ShieldCheck, Smartphone } from 'lucide-react';

interface Release {
  version: string; file: string; sizeBytes: number; sha256: string; releaseDate: string; notes?: string;
}

/** Public link technicians open on their phone (also works shared via WhatsApp). */
const pageUrl = () => `${window.location.origin}/#/app`;

const STEPS = [
  'Tap "Download app" below. If Chrome warns that the file can harm your device, tap "Download anyway" — it is the company app.',
  'Open the downloaded file. If asked, allow Chrome (or your browser) to "Install unknown apps" — Android will take you to the setting.',
  'Tap Install, then open FleetOps Technician and sign in.',
  'Allow Location "all the time" and Notifications when asked — this is what keeps GPS running with the screen off.',
];

/**
 * Standalone (#/app) and in-dashboard download page for the Android technician app.
 * Reads /downloads/latest.json so publishing a new version = replace the APK + that JSON.
 */
export const AppDownloadPage: React.FC<{ embedded?: boolean }> = ({ embedded = false }) => {
  const [rel, setRel] = useState<Release | null>(null);
  const [err, setErr] = useState(false);
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    fetch('/downloads/latest.json', { cache: 'no-store' })
      .then(r => (r.ok ? r.json() : Promise.reject()))
      .then(setRel).catch(() => setErr(true));
  }, []);

  const mb = rel ? (rel.sizeBytes / 1_048_576).toFixed(1) : '';
  const share = () => {
    const text = `Install the FleetOps Technician app on your phone (Android): ${pageUrl()}`;
    window.open(`https://wa.me/?text=${encodeURIComponent(text)}`, '_blank', 'noopener');
  };
  const copy = async () => {
    try { await navigator.clipboard.writeText(pageUrl()); setCopied(true); setTimeout(() => setCopied(false), 2000); } catch { /* clipboard blocked */ }
  };

  return (
    <div className={embedded ? 'space-y-4 max-w-2xl' : 'min-h-screen bg-slate-950 text-white px-4 py-8'}>
      <div className={embedded ? 'space-y-4' : 'max-w-md mx-auto space-y-5'}>
        <div className="flex items-center gap-3">
          <div className="w-12 h-12 rounded-2xl bg-emerald-500/15 text-emerald-500 flex items-center justify-center"><Smartphone size={24} /></div>
          <div>
            <h1 className={`text-xl font-bold ${embedded ? 'text-slate-900' : ''}`}>FleetOps Technician</h1>
            <p className={`text-xs ${embedded ? 'text-slate-500' : 'text-slate-400'}`}>Android app · GPS keeps running in the background</p>
          </div>
        </div>

        <div className={`rounded-2xl border p-4 space-y-3 ${embedded ? 'bg-white border-slate-200' : 'bg-slate-900 border-slate-800'}`}>
          {err && <p className="text-sm text-rose-500">Could not load the latest release. Please try again.</p>}
          {!rel && !err && <div className="h-10 rounded-lg bg-slate-700/20 animate-pulse" />}
          {rel && (
            <>
              <div className="flex items-baseline justify-between text-sm">
                <span className={embedded ? 'text-slate-600' : 'text-slate-300'}>Version <b>{rel.version}</b> · {mb} MB</span>
                <span className="text-xs text-slate-400">{rel.releaseDate}</span>
              </div>
              <a href={`/downloads/${rel.file}`} download
                 className="flex items-center justify-center gap-2 w-full py-3 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white font-semibold">
                <Download size={18} /> Download app
              </a>
              <p className="flex items-start gap-1.5 text-[11px] text-slate-400 break-all">
                <ShieldCheck size={13} className="shrink-0 mt-0.5" /> SHA-256: {rel.sha256}
              </p>
            </>
          )}
        </div>

        <div className={`rounded-2xl border p-4 ${embedded ? 'bg-white border-slate-200' : 'bg-slate-900 border-slate-800'}`}>
          <div className={`text-sm font-semibold mb-2 ${embedded ? 'text-slate-800' : ''}`}>How to install</div>
          <ol className={`space-y-2 text-sm list-decimal pl-5 ${embedded ? 'text-slate-600' : 'text-slate-300'}`}>
            {STEPS.map(s => <li key={s}>{s}</li>)}
          </ol>
        </div>

        {embedded && (
          <div className="rounded-2xl border border-slate-200 bg-white p-4 space-y-3">
            <div className="text-sm font-semibold text-slate-800">Share with technicians</div>
            <div className="flex items-center gap-2">
              <code className="flex-1 text-xs bg-slate-100 rounded-lg px-3 py-2 truncate">{pageUrl()}</code>
              <button onClick={copy} className="flex items-center gap-1 text-xs px-3 py-2 rounded-lg border border-slate-300 hover:bg-slate-50">
                {copied ? <Check size={14} /> : <Copy size={14} />} {copied ? 'Copied' : 'Copy'}
              </button>
              <button onClick={share} className="flex items-center gap-1 text-xs px-3 py-2 rounded-lg bg-emerald-600 text-white hover:bg-emerald-700">
                <MessageCircle size={14} /> WhatsApp
              </button>
            </div>
            <p className="text-[11px] text-slate-400">
              To release an update, replace <code>public/downloads/FleetOps-Technician.apk</code> and edit <code>latest.json</code> (version, size, SHA-256), then deploy.
            </p>
          </div>
        )}
      </div>
    </div>
  );
};
