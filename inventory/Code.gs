function buildInventory(book) {
  const read = name => {
    const s = book.getSheetByName(name);
    if (!s) throw Error('Missing sheet '+name);
    return s.getRange(1,1,s.getLastRow(),17).getValues();
  };
  const clean = v => String(v || '').trim();
  const num = v => Number.isFinite(v) ? v : null;
  const master = new Map();
  for(const r of read('Part_Master').slice(4)){
    const code=clean(r[0]);
    if(!code || !r[1]) continue;
    if(master.has(code)) { master.get(code).duplicate=true; continue; }
    master.set(code,{name:clean(r[1]),rate:num(r[7]),unit:clean(r[5]),total:num(r[14])});
  }
  const cities = read('City_Inventory')[4].slice(3,17).map(clean);
  if(cities.includes('') || new Set(cities).size!==14) throw Error('Check city headers');
  function matrix(name, header=5) {
    const rows=read(name), labels=rows[header-1].map(clean);
    if(labels[0]!=='Part Code') throw Error('Check header in '+name);
    const indices=cities.map(c=>labels.indexOf(c));
    if(indices.some(i=>i<3)) throw Error('Missing city in '+name);
    const map=new Map();
    for(const row of rows.slice(header)){
      const code=clean(row[0]);
      if(!code) continue;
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
  const rows=[];
  for(const code of new Set([...stock.keys(),...refill.keys(),...plan.keys()])){
    const {name,rate,unit,total}=master.get(code);
    const values=stock.get(code);
    const mismatch=values && total!==null && Math.abs(values.reduce((a,b)=>a+(b||0),0)-total)>0.0001;
    cities.forEach((city,i)=>{
      const hand=values?.[i]??null, incoming=transit.get(code)?.[i]??null;
      const used=usage.get(code)?.[i]??null, qty=refill.get(code)?.[i]??null, planned=plan.get(code)?.[i]??null;
      const issue=master.get(code).duplicate?'Duplicate master code':!values?'Missing inventory code': [hand,incoming,used,qty].some(v=>v===null||v<0) ? 'Check balance or inputs' : mismatch?'Master total differs':'';
      rows.push({city,code,name,rate,unit,hand,incoming,used,qty,planned,issue});
    });
  }
  return {days,rows};
}

function syncInventory(){
  const lock=LockService.getScriptLock();
  if(!lock.tryLock(1000)) return;
  try {
    const {SHEET_ID,PROJECT_REF,PUBLISHABLE_KEY,WRITE_TOKEN}=PropertiesService.getScriptProperties().getProperties();
    if(!SHEET_ID||!PUBLISHABLE_KEY||!WRITE_TOKEN||!/^[a-z0-9]{20}$/.test(PROJECT_REF||'')) throw Error('Check script properties');
    const snapshot=buildInventory(SpreadsheetApp.openById(SHEET_ID));
    const res=UrlFetchApp.fetch('https://'+PROJECT_REF+'.supabase.co/rest/v1/rpc/fleet_inventory_push',{
      method:'post',contentType:'application/json',headers:{apikey:PUBLISHABLE_KEY},
      payload:JSON.stringify({token:WRITE_TOKEN,snapshot}),muteHttpExceptions:true,followRedirects:false
    });
    if(res.getResponseCode()>=300) throw Error('Inventory sync failed HTTP '+res.getResponseCode());
    console.log('Synced '+snapshot.rows.length+' rows');
  } finally { lock.releaseLock(); }
}

function startInventory(){
  syncInventory();
  ScriptApp.getProjectTriggers().filter(t=>t.getHandlerFunction()==='syncInventory').forEach(t=>ScriptApp.deleteTrigger(t));
  ScriptApp.newTrigger('syncInventory').timeBased().everyMinutes(5).create();
}
