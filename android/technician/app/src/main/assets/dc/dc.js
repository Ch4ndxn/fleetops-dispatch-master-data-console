'use strict';
const map = L.map('map',{attributionControl:false, zoomControl:false, maxZoom:19});
L.control.zoom({position:'topright'}).addTo(map);
L.control.attribution({prefix:false}).addTo(map);
const tiles=L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{
 maxZoom:19,attribution:'© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
}).addTo(map);
tiles.on('tileerror',()=>document.getElementById('notice').hidden=false);
tiles.on('tileload',()=>document.getElementById('notice').hidden=true);
const layer=L.layerGroup().addTo(map);
let last='',points=[];
function fit(){
 if(points.length) map.fitBounds(L.latLngBounds(points),{paddingTopLeft:[35,45],paddingBottomRight:[62,40],maxZoom:15,animate:false});
}
window.renderDCs=function(data){
 layer.clearLayers();
 points=data.sites.map(s=>[s.lat,s.lng]);
 const next=JSON.stringify(points);
 if(next!==last){last=next;fit()}
 if(data.gps) L.circleMarker(data.gps,{radius:7,color:'white',weight:3,fillColor:'#087764',fillOpacity:1}).addTo(layer).bindTooltip('Last GPS fix');
 data.sites.forEach((s,i)=>{
   const el=document.createElement('span');el.textContent=s.name;
   const pin=L.marker(points[i],{title:s.name,alt:s.name,icon:L.divIcon({
       className:'badge'+(s.mine?' mine':''),html:String(Number(s.count)),iconSize:[34,34]})}).addTo(layer);
   pin.bindTooltip(el,{permanent:points.length===1,direction:'top',offset:[0,-15]});
   pin.on('click',()=>{window.location.href='fleetops://dc/'+s.index});
 });
};
window.fitDCs=fit;
new ResizeObserver(()=>{map.invalidateSize();fit()}).observe(document.getElementById('map'));
