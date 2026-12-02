import { extractReportLocation } from '../services/reports/merge-reports.ts';
import type { ReportItem } from '../services/reports/models.ts';
import { campusMapBounds, campusOutline, isInCampusMap } from './campus-geography.ts';
import './campus-map.css';

interface CampusMapProps {
  items: readonly ReportItem[];
  selectedId?: string;
  onSelect: (item: ReportItem) => void;
}

const [west, south, east, north] = campusMapBounds;

function project(lon: number, lat: number) {
  // The inset keeps markers inside the frame even at the edges of the catalog.
  return {
    left: `${5 + (90 * (lon - west)) / (east - west)}%`,
    top: `${5 + (90 * (north - lat)) / (north - south)}%`,
  };
}

const campusShape = `polygon(${campusOutline.map(([lon, lat]) => {
  const { left, top } = project(lon, lat);
  return `${left} ${top}`;
}).join(', ')})`;

export function CampusMap({ items, selectedId, onSelect }: CampusMapProps) {
  const markers = useMemo(() => items.flatMap((item) => {
    const { id, payload, priority, type } = item.message;
    const location = extractReportLocation(payload);
    if (!location || !isInCampusMap(location.lon, location.lat)) return [];
    return [{ item, style: project(location.lon, location.lat), label: `${priority} · ${type} · ${id.slice(0, 8)}` }];
  }), [items]);
  return (
    <figure className="campus-map">
      <div className="campus-map__plot" role="group" aria-label="Ubicaciones de reportes en el área del campus">
        <span className="campus-map__north" aria-label="Norte hacia arriba">↑ N</span>
        <div className="campus-map__outline" style={{ clipPath: campusShape }} aria-hidden="true" />
        {markers.map((marker) => (
          <ReportMarker key={marker.item.message.id} marker={marker}
            selected={selectedId === marker.item.message.id} onSelect={onSelect} />
        ))}
      </div>
      <figcaption className="campus-map__caption">
        <span>Perímetro de Ciudad Universitaria</span>
        <a href="https://www.openstreetmap.org/copyright">© OpenStreetMap contributors</a>
      </figcaption>
    </figure>
  );
}
import { memo, useMemo } from 'react';

const ReportMarker = memo(function ReportMarker({ marker, selected, onSelect }: {
  marker: { item: ReportItem; style: ReturnType<typeof project>; label: string };
  selected: boolean;
  onSelect: CampusMapProps['onSelect'];
}) {
  return <button className="campus-map__marker" type="button" style={marker.style}
    title={marker.label} aria-label={marker.label} aria-pressed={selected}
    data-priority={marker.item.message.priority} onClick={() => onSelect(marker.item)} />;
});
