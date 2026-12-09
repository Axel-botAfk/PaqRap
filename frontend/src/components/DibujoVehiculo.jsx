import React from 'react';

/** Silueta de cada tipo de unidad; se usa igual en el mapa y en la leyenda. */
export default function DibujoVehiculo({ tipo, semaforo = false }) {
  if (semaforo) return <SiluetaSemaforo tipo={tipo} />;
  switch (tipo) {
    case 'AUTO':
      return <g strokeLinejoin="round">
        <path d="M13 2.5Q16 1 19 2.5L21.3 5.6Q23 8.1 23 12v12.5q0 5.7-4.2 6.1h-5.6Q9 30.2 9 24.5V12q0-3.9 1.7-6.4Z"
          fill="#1565C0" stroke="#0D47A1" strokeWidth="1.2" />
        <path d="M12.3 5.1Q16 3.6 19.7 5.1l1.2 2.4Q16 6.6 11.1 7.5Z" fill="#0D47A1" />
        <path d="M11.6 8.4Q16 7.1 20.4 8.4l-.8 3.7Q16 11.3 12.4 12.1Z" fill="#BBD9F5" />
        <path d="M12.4 13Q16 12.2 19.6 13l.8 8.8Q16 22.9 11.6 21.8Z" fill="#BBD9F5" />
        <path d="M11.7 22.9Q16 24 20.3 22.9l-.7 3.5Q16 27.2 12.4 26.4Z" fill="#BBD9F5" />
        <path d="M9.8 11.6 11.5 13v8.4l-1.7 1.5Zm12.4 0L20.5 13v8.4l1.7 1.5Z"
          fill="#0D47A1" />
        <path d="M12.4 13 11.6 21.8M19.6 13l.8 8.8" fill="none" stroke="#0D47A1" strokeWidth=".65" />
        <path d="M9 13.3 7.7 14.2v2.6L9 16.3Zm14 0 1.3.9v2.6l-1.3-.5Z" fill="#0D47A1" />
        <path d="M10.1 4.8 12.4 3.5l-.7 2.4-1.9.6Zm11.8 0-2.3-1.3.7 2.4 1.9.6Z" fill="#EAF5FF" />
        <path d="M10 27.4 12 28l-.2 1.5-1.7-.6Zm12 0-2 .6.2 1.5 1.7-.6Z" fill="#C4B5FD" />
      </g>;
    case 'MOTO':
      return <g transform="rotate(-90 16 16)" strokeLinecap="round" strokeLinejoin="round">
        <circle cx="6.5" cy="24" r="5" fill="#fff" stroke="#26354F" strokeWidth="2" />
        <circle cx="25.5" cy="24" r="5" fill="#fff" stroke="#26354F" strokeWidth="2" />
        <path d="m6.5 24 7-11 7 11H6.5M25.5 24 20 9l1-2h4" fill="none" stroke="#26354F" strokeWidth="1.5" />
        <path d="m4 14 7-1 4 4-5 3H4Z" fill="#7C3AED" stroke="#4C1D95" strokeWidth="1" />
        <path d="M12 12q4-4 8 1l1 5-7-1Z" fill="#7C3AED" stroke="#4C1D95" strokeWidth="1" />
        <path d="M5 12h8" stroke="#26354F" strokeWidth="3" />
        <rect x="12" y="18" width="7" height="5" rx="1" fill="#64748B" stroke="#26354F" strokeWidth="1" />
        <path d="M17 25h6" stroke="#26354F" strokeWidth="2" />
        <circle cx="21.5" cy="11.5" r="1.5" fill="#E0E7FF" stroke="#4C1D95" />
      </g>;
    case 'BICICLETA':
      // Perfil con dos ruedas y cuadro abierto; el frente apunta arriba como los otros iconos.
      return <g transform="rotate(-90 16 16)" strokeLinecap="round" strokeLinejoin="round">
        <circle cx="7.4" cy="23" r="5.4" fill="#FFFFFF" stroke="#26354F" strokeWidth="1.8" />
        <circle cx="25" cy="23" r="5.4" fill="#FFFFFF" stroke="#26354F" strokeWidth="1.8" />
        <g fill="none" stroke="#334155" strokeWidth=".7">
          <path d="M2 23h10.8M7.4 17.6v10.8M19.6 23h10.8M25 17.6v10.8" />
        </g>
        <g fill="none" stroke="#6366F1" strokeWidth="2">
          <path d="M7.4 23 13 12.5 18 23H7.4ZM13 12.5h8.5L18 23M25 23 20.5 9" />
        </g>
        <path d="M20.5 9 21.3 6.5h4" fill="none" stroke="#26354F" strokeWidth="1.7" />
        <path d="M10.5 10.6h6" fill="none" stroke="#26354F" strokeWidth="2.5" />
        <path d="M13 10.6v2.2" fill="none" stroke="#26354F" strokeWidth="1.4" />
        <circle cx="18" cy="23" r="1.7" fill="#FFFFFF" stroke="#26354F" strokeWidth="1" />
        <path d="m18 23 2 2.5h2M18 23l-2-2.5h-2" fill="none" stroke="#26354F" strokeWidth="1" />
      </g>;
    case 'CAMION':
      return <g fill="none" stroke="#754d98" strokeWidth="2.3" strokeLinecap="round" strokeLinejoin="round">
        <path d="M3 10h17v12H3zM20 14h5l4 5v3h-9z" fill="#ede5f5" />
        <circle cx="9" cy="23" r="2.2" fill="#754d98" /><circle cx="24" cy="23" r="2.2" fill="#754d98" />
      </g>;
    default:
      return <g fill="none" stroke="#0b3644" strokeWidth="2.4"><rect x="8" y="8" width="16" height="16" rx="3" /><path d="M16 11v7m0 3v1" /></g>;
  }
}

const OSCURO = '#1e293b';
const LUZ = 'var(--luz, #c3cad5)';

/**
 * Silueta para el semáforo de carga: el cuerpo entero toma el color con un contorno oscuro, para que
 * el verde y el ámbar se lean sobre el mapa claro aun con el ícono a 16 px. Las ventanas y ruedas
 * quedan en oscuro y no tapan el color.
 */
function SiluetaSemaforo({ tipo }) {
  switch (tipo) {
    case 'AUTO':
      // Techo, capó y maletero van del color de la carga; solo una línea de parabrisas marca el frente.
      return <g strokeLinejoin="round" strokeLinecap="round" transform="translate(16 0) scale(1.3 1) translate(-16 0)">
        <path d="M13 2.5Q16 1 19 2.5L21.3 5.6Q23 8.1 23 12v12.5q0 5.7-4.2 6.1h-5.6Q9 30.2 9 24.5V12q0-3.9 1.7-6.4Z"
          fill={LUZ} stroke={OSCURO} strokeWidth="1.3" />
        <path d="M11.9 9.6Q16 8.4 20.1 9.6" fill="none" stroke={OSCURO} strokeWidth="1.5" opacity=".75" />
        <path d="M12.3 24.6Q16 25.6 19.7 24.6" fill="none" stroke={OSCURO} strokeWidth="1.2" opacity=".6" />
        <path d="M9 12.6 7.4 13.6v2.6L9 15.8Zm14 0 1.6 1v2.6L23 15.8Z" fill={OSCURO} />
      </g>;
    case 'MOTO':
      return <g transform="rotate(-90 16 16)" strokeLinecap="round" strokeLinejoin="round" stroke={OSCURO}>
        <circle cx="6.5" cy="24" r="4.6" fill={LUZ} strokeWidth="2.2" />
        <circle cx="25.5" cy="24" r="4.6" fill={LUZ} strokeWidth="2.2" />
        <path d="m6.5 24 7-11 7 11M25.5 24 20 9l1-2h4" fill="none" strokeWidth="2" />
        <path d="m3 14 8-2 9 1 1.5 6-8 2H3Z" fill={LUZ} strokeWidth="1.6" />
      </g>;
    case 'BICICLETA':
      return <g transform="rotate(-90 16 16)" strokeLinecap="round" strokeLinejoin="round" stroke={OSCURO}>
        <circle cx="7.4" cy="23" r="5" fill={LUZ} strokeWidth="2.2" />
        <circle cx="25" cy="23" r="5" fill={LUZ} strokeWidth="2.2" />
        <path d="M7.4 23 13 12.5h8.5L18 23Z" fill={LUZ} strokeWidth="2.2" />
        <path d="M25 23 20.5 9l.8-2.5h4M10.5 10.6h6M13 12.5 18 23" fill="none" strokeWidth="2.2" />
      </g>;
    case 'CAMION':
      return <g stroke={OSCURO} strokeWidth="2" strokeLinejoin="round">
        <path d="M3 9h17v13H3zM20 13h5l4 5v4h-9z" fill={LUZ} />
        <circle cx="9" cy="23" r="2.4" fill={OSCURO} /><circle cx="24" cy="23" r="2.4" fill={OSCURO} />
      </g>;
    default:
      return <rect x="8" y="8" width="16" height="16" rx="3" fill={LUZ} stroke={OSCURO} strokeWidth="2" />;
  }
}

export function IconoLeyenda({ tipo, texto, nivel = 'sin-datos', titulo }) {
  return <span className="leyenda-vehiculo" title={titulo}>
    <svg className={`vehiculo-dibujo mapa-carga-${nivel}`} viewBox="0 0 32 32" aria-hidden="true">
      <DibujoVehiculo tipo={tipo} semaforo /></svg>{texto}</span>;
}
