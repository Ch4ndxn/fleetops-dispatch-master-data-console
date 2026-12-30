import React, { useEffect, useRef } from 'react';
import * as L from 'leaflet';

export interface TechMarker {
  lat: number;
  lng: number;
  color: string;
  label: string;
  accuracy?: number | null;
  hollow?: boolean; // last-known (not live) markers are drawn hollow
}

interface Props {
  marker?: TechMarker | null;
  /** Recorded route segments; each is drawn separately so gaps are never bridged. */
  segments?: [number, number][][];
  centers?: { lat: number; lng: number; name: string }[];
  follow?: boolean;
  /** Increment to re-centre the map on the marker (or fit the route). */
  focusToken?: number;
  height?: number;
}

export const TechMap: React.FC<Props> = ({
  marker, segments = [], centers = [], follow = false, focusToken = 0, height = 380,
}) => {
  const elRef = useRef<HTMLDivElement>(null);
  const mapRef = useRef<L.Map | null>(null);
  const layerRef = useRef<L.LayerGroup | null>(null);

  useEffect(() => {
    if (!elRef.current || mapRef.current) return;
    const map = L.map(elRef.current, { center: [22.5, 79], zoom: 5 });
    L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      attribution: '© OpenStreetMap contributors', maxZoom: 19,
    }).addTo(map);
    layerRef.current = L.layerGroup().addTo(map);
    mapRef.current = map;
    return () => { map.remove(); mapRef.current = null; };
  }, []);

  // Redraw overlays whenever inputs change
  useEffect(() => {
    const layer = layerRef.current;
    if (!layer) return;
    layer.clearLayers();

    centers.forEach(c => {
      L.circleMarker([c.lat, c.lng], { radius: 4, color: '#2563eb', weight: 1, fillColor: '#60a5fa', fillOpacity: 0.8 })
        .bindTooltip(c.name).addTo(layer);
    });

    segments.forEach(seg => {
      if (seg.length > 1) L.polyline(seg, { color: '#2563eb', weight: 4, opacity: 0.85 }).addTo(layer);
      else if (seg.length === 1) L.circleMarker(seg[0], { radius: 4, color: '#2563eb', fillOpacity: 1 }).addTo(layer);
    });
    // Start / end of the recorded route
    const first = segments[0]?.[0];
    const lastSeg = segments[segments.length - 1];
    const last = lastSeg?.[lastSeg.length - 1];
    if (first) L.circleMarker(first, { radius: 7, color: '#fff', weight: 2, fillColor: '#16a34a', fillOpacity: 1 }).bindTooltip('Start').addTo(layer);
    if (last && segments.length) L.circleMarker(last, { radius: 7, color: '#fff', weight: 2, fillColor: '#dc2626', fillOpacity: 1 }).bindTooltip('End').addTo(layer);

    if (marker) {
      if (marker.accuracy && marker.accuracy > 0) {
        L.circle([marker.lat, marker.lng], { radius: marker.accuracy, color: marker.color, weight: 1, fillOpacity: 0.08 }).addTo(layer);
      }
      L.circleMarker([marker.lat, marker.lng], {
        radius: 11, color: marker.color, weight: 4,
        fillColor: '#fff', fillOpacity: marker.hollow ? 0.9 : 1,
      }).bindPopup(marker.label).addTo(layer);
      L.circleMarker([marker.lat, marker.lng], {
        radius: 5, color: marker.color, fillColor: marker.color, fillOpacity: marker.hollow ? 0.3 : 1, weight: 0,
      }).addTo(layer);
      if (follow) mapRef.current?.panTo([marker.lat, marker.lng]);
    }
  }, [marker, segments, centers, follow]);

  // Explicit (re)focus
  useEffect(() => {
    const map = mapRef.current;
    if (!map) return;
    const pts = segments.flat();
    if (pts.length > 1) map.fitBounds(L.latLngBounds(pts), { padding: [30, 30], maxZoom: 16 });
    else if (pts.length === 1) map.setView(pts[0], 15);
    else if (marker) map.setView([marker.lat, marker.lng], 15);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [focusToken]);

  return <div ref={elRef} style={{ height }} className="w-full rounded-xl border border-slate-200 overflow-hidden z-0" />;
};

