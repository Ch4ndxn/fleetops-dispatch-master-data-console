export function activeTime(seconds?:number|null){
  if(seconds==null || !Number.isFinite(seconds) || seconds<0)return '—';
  const n=Math.floor(seconds);
  return [Math.floor(n/3600), Math.floor(n/60)%60, n%60].map(x=>String(x).padStart(2,'0')).join(':');
}
