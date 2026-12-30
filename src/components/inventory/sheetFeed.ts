// Query only inventory ranges. Parse the response as data, never as executable script.
export async function sheetFeed(id:string) {
  if(!/^[A-Za-z0-9_-]{20,120}$/.test(id)) throw Error('Invalid sheet ID');
  const sheets:Record<string,any[][]>={};
  const ranges:Record<string,number>={Part_Master:4,City_Inventory:5,Calc_Transit:5,Calc_Usage:5,Refill_Plan:5,Part_Wise_Order_Plan:8,Settings:13};
  await Promise.all(Object.entries(ranges).map(async ([sheet,start])=>{
    const single=sheet==='Settings';
    try {
    const params=new URLSearchParams({sheet,range:single?'E13:E13':'A'+start+':Q3000',headers:single?'0':'1',tqx:'out:json'});
    const res=await fetch('https://docs.google.com/spreadsheets/d/'+id+'/gviz/tq?'+params,{cache:'no-store',credentials:'omit',signal:AbortSignal.timeout(30000)});
    if(!res.ok) throw Error('HTTP '+res.status);
    const raw=await res.text();
    const table=JSON.parse(raw.slice(raw.indexOf('{'),raw.lastIndexOf('}')+1)).table;
    if(!table?.rows?.length)throw Error("No rows returned. Check tab permissions and range.");
    const data=table.rows.map((r:any)=>table.cols.map((_:any,i:number)=>r.c[i]?.v??null));
    const pad=Array.from({length:start-1},()=>[] as any[]);
    sheets[sheet]=single?[...pad,[null,null,null,null,data[0][0]]]:[...pad,table.cols.map((c:any)=>c.label),...data];
    } catch(e){throw Error(sheet+" — "+(e instanceof Error?e.message:"Read failed"))}
  }));
  return combine(sheets);
}

export function combine(sheets:Record<string,any[][]>){
  const read=(name:string)=>sheets[name];
  const clean = (v:any) => String(v || '').trim();
  const num = (v:any) => Number.isFinite(v) ? v : typeof v==="string" && /^-?\d+(\.\d+)?$/.test(v.trim()) ? Number(v) : null;
  const master = new Map();
  for(const r of read('Part_Master').slice(4)){
    const code=clean(r[0]);
    if(!code || !r[1]) continue;
    if(master.has(code)) { master.get(code).duplicate=true; continue; }
    master.set(code,{name:clean(r[1]),rate:num(r[7]),unit:clean(r[5]),total:num(r[14])});
  }
  const cities = read('City_Inventory')[4].slice(3,17).map(clean);
  if(cities.includes('') || new Set(cities).size!==14) throw Error('Check city headers');
  function matrix(name:string, header=5) {
    const rows=read(name), labels=rows[header-1].map(clean);
    if(labels[0]!=='Part Code') throw Error('Check header in '+name);
    const indices=cities.map(c=>labels.indexOf(c));
    if(indices.some(i=>i<3)) throw Error('Missing city in '+name);
    const map=new Map();
    for(const row of rows.slice(header)){
      const code=clean(row[0]);
      // Google can display an invalid numeric zero part ID as an accounting dash.
      // Keep its refill row from the other matrices flagged as missing stock.
      if(!code||code==="0"||/^[-–—]+$/.test(code)) continue;
      if(!master.has(code)||map.has(code)) throw Error('Check part '+code+' in '+name);
      map.set(code,indices.map(i=>num(row[i])));
    }
    if(!map.size) throw Error('Empty '+name);
    return map;
  }
  const stock=matrix('City_Inventory'), usage=matrix('Calc_Usage'), transit=matrix('Calc_Transit');
  const refill=matrix('Refill_Plan'), plan=matrix('Part_Wise_Order_Plan',8);
  const days=num(read('Settings')[12][4]);
  if(!days || days<0) throw Error('Check usage period');
  const rows:any[]=[];
  for(const code of new Set([...stock.keys(),...refill.keys(),...plan.keys()])){
    const {name,rate,unit,total}=master.get(code);
    const values=stock.get(code);
    const mismatch=values && total!==null && Math.abs(values.reduce((a:number,b:number)=>a+(b||0),0)-total)>0.0001;
    cities.forEach((city,i)=>{
      const hand=values?.[i]??null, incoming=transit.get(code)?.[i]??null;
      const used=usage.get(code)?.[i]??null, qty=refill.get(code)?.[i]??null, planned=plan.get(code)?.[i]??null;
      const issue=master.get(code).duplicate?'Duplicate master code':!values?'Missing inventory code': [hand,incoming,used,qty].some(v=>v===null||v<0) ? 'Check balance or inputs' : mismatch?'Master total differs':'';
      rows.push({city,code,name,rate,unit,hand,incoming,used,qty,planned,issue});
    });
  }
  return {days,rows};
}
