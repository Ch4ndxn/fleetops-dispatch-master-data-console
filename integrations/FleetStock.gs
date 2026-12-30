// PRIVATE. Only use in a standalone, unshared Apps Script project under a sheet editor account.
// Open script.google.com, create a new project, paste this whole file and run installFleetStock once.
// Review the access prompt and check Executions for any sync errors. Do not share or publish this script.
// Never manually duplicate FleetOps entries in Consumption_Log. Existing duplicates stop the sync.
function installFleetStock(){
  syncFleetStock();
  if(!ScriptApp.getProjectTriggers().some(t=>t.getHandlerFunction()==='syncFleetStock'))
    ScriptApp.newTrigger('syncFleetStock').timeBased().everyMinutes(5).create();
}
function syncFleetStock(){
  const lock=LockService.getScriptLock();
  if(!lock.tryLock(5000))return;
  try{
    const ss=SpreadsheetApp.openById('11tchnfi-epqvrr5PJxgQqguDGr9SBra1xZAz2tOrZmI');
    const log=ss.getSheetByName('Consumption_Log'),stock=ss.getSheetByName('City_Inventory');
    const call=body=>{
      const response=UrlFetchApp.fetch('https://fiuyaoxecouuxmrdqqot.supabase.co/rest/v1/rpc/fleet_bag_sync',{
        method:'post',contentType:'application/json',headers:{apikey:'__PUBLIC__'},
        payload:JSON.stringify({p:{key:'__PRIVATE__',...body}}),muteHttpExceptions:true,followRedirects:false});
      if(response.getResponseCode()!==200)throw Error('Sync failed or stock changed. Check the sheet and retry.');
      return JSON.parse(response.getContentText());
    };
    const snapshot=call({});
    const cells=log.getRange(5,1,Math.min(3022,log.getMaxRows())-4,16).getValues();
    const header=cells.shift();
    if(header[0]!=='Date Used'||header[5]!=='Qty Used'||header[14]!=='Remarks')throw Error('Unexpected log layout');
    const list=stock.getRange(5,1,stock.getLastRow()-4,17).getValues();
    const cities=list.shift();
    const names=new Map(list.filter(r=>r[0]).map(r=>[String(r[0]).trim(),r[1]]));
    const safe=s=>/^[=+@-]/.test(String(s))?"'"+s:String(s||'');
    const empty=r=>[0,1,2,5,6,7,8,14].every(i=>r[i]==='');
    for(const u of snapshot.logs){
      const tag='FleetOps#'+u.request;
      const exists=cells.filter(r=>String(r[14]).startsWith(tag));
      if(exists.length){
        const r=exists[0];
        if(exists.length!==1||r[1]!==u.city||String(r[3]).trim()!==u.sku||Number(r[5])!==u.qty||String(r[7])!==u.ticket)
          throw Error('Verify prior FleetOps entry for '+u.ticket);
        continue;
      }
      if(cells.some(r=>String(r[7]).trim()===u.ticket&&String(r[3]).trim()===u.sku&&!String(r[14]).startsWith('FleetOps#')))
        throw Error('Review possible manual duplicate on '+u.ticket);
      const index=cells.findIndex(empty), row=index+6;
      if(index<0||!names.has(u.sku)||!cities.includes(u.city))throw Error('Check empty rows, city and SKU');
      const range=log.getRange(row,1,1,16);
      const formulas=range.getFormulas()[0];
      if(!empty(range.getValues()[0])||!formulas[3]||[0,1,2,5,6,7,8,14].some(i=>formulas[i]))throw Error('Review log row '+row);
      const r=range.getValues()[0].map((v,i)=>formulas[i]||v);
      r[0]=new Date(u.used_at);r[1]=u.city;r[2]=safe(u.sku+' | '+names.get(u.sku));
      r[5]=u.qty;r[6]=safe(u.vehicle);r[7]=safe(u.ticket);r[8]=u.warranty;
      r[14]=tag+' · '+u.employee+' · '+(u.note||'');
      range.setValues([r]);cells[index]=r;
    }
    SpreadsheetApp.flush();
    if(snapshot.logs.length){
      const after=log.getRange(6,1,cells.length,15).getValues();
      for(const u of snapshot.logs){
        if(!after.some(r=>String(r[14]).startsWith('FleetOps#'+u.request)&&String(r[3]).trim()===u.sku&&r[5]===u.qty))
          throw Error('Check formula results for '+u.ticket);
      }
    }
    const matrix=stock.getRange(6,1,list.length,17).getValues();
    const balances=snapshot.versions.map(([city,sku,version])=>{
      const matches=matrix.filter(r=>String(r[0]).trim()===sku);
      const col=cities.indexOf(city);
      if(matches.length!==1||col<3||typeof matches[0][col]!=='number')throw Error('Verify stock for '+city+' '+sku);
      return [city,sku,matches[0][col],version];
    });
    if(!call({balances}).saved)throw Error('No sync confirmation');
  }finally{lock.releaseLock();}
}
