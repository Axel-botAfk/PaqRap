import React, { useEffect, useState } from 'react';
import { api } from '../services/api.js';
import { fecha, numero } from '../formato.js';
import { situacionDelBloqueo } from '../bloqueoManual.js';
import BloqueoNuevo from './BloqueoNuevo.jsx';
import BloqueoCargaOperacion from './BloqueoCargaOperacion.jsx';
import BloqueoCargaMasiva from './BloqueoCargaMasiva.jsx';
import IconoUI from '../components/IconoUI.jsx';

const SECCIONES = [['registrados', 'Registrados'], ['nuevo', 'Registrar manual'], ['masiva', 'Desde archivo']];
const SITUACION = { VIGENTE: ['Vigente', 'a'], PROXIMO: ['Próximo', 'n'], TERMINADO: ['Terminado', 'v'] };

/**
 * Bloqueos, aparte de los pedidos. En la operación día a día se registran a mano o por archivo y
 * se ven los vigentes; en simulación solo hay carga mensual a la base MySQL (la de siempre, que
 * antes vivía dentro de «Carga masiva»).
 */
export default function HojaBloqueos({ enOperacion, operacion, fuente, periodo, alActualizarDatos = () => {} }) {
  const [seccion, setSeccion] = useState('registrados');
  const [lista, setLista] = useState([]);
  const [version, setVersion] = useState(0);
  const [errorLista, setErrorLista] = useState('');
  const id = operacion?.id;

  useEffect(() => {
    if (!enOperacion || !id) { setLista([]); return undefined; }
    let activo = true;
    const cargar = () => api.bloqueos(id)
      .then(datos => { if (activo) { setLista(datos); setErrorLista(''); } })
      .catch(e => { if (activo) setErrorLista(e.message); });
    cargar();
    const intervalo = setInterval(cargar, 5000);
    return () => { activo = false; clearInterval(intervalo); };
  }, [enOperacion, id, version]);

  if (!enOperacion) {
    return fuente === 'MYSQL'
      ? <>
        <p className="nota nota-carga"><IconoUI nombre="info" size={24} /><span>Carga mensual de bloqueos para las
          corridas de simulación. Para la operación día a día cambie el destino de arriba.</span></p>
        <BloqueoCargaMasiva periodo={periodo} alActualizarDatos={alActualizarDatos} />
      </>
      : <p className="nota nota-carga"><IconoUI nombre="info" size={24} /><span>Este servidor trabaja con archivos, no con
        la base MySQL, así que la carga mensual de bloqueos de simulación no está disponible. Los bloqueos de la
        operación día a día se registran con el destino «Operación día a día».</span></p>;
  }

  const alRegistrar = () => { setVersion(v => v + 1); alActualizarDatos(); };
  const filas = [...lista].sort((a, b) => String(a.inicio).localeCompare(String(b.inicio)));

  return <>
    <div className="filtro-opciones carga-modos" role="tablist" aria-label="Pantallas de bloqueos">
      {SECCIONES.map(([clave, titulo]) => <button key={clave} type="button" role="tab"
        aria-selected={seccion === clave} className={seccion === clave ? 'activo' : ''}
        onClick={() => setSeccion(clave)}>{titulo}</button>)}
    </div>

    {seccion === 'nuevo' && <BloqueoNuevo operacion={operacion} alRegistrar={alRegistrar} />}
    {seccion === 'masiva' && <BloqueoCargaOperacion operacion={operacion} alRegistrar={alRegistrar} />}
    {seccion === 'registrados' && <div className="card">
      <header><h2>BLOQUEOS DE LA OPERACIÓN · {numero(filas.length)}</h2></header>
      {!operacion && <p className="flota-mensaje flota-error" role="alert" style={{ margin: 16 }}>No hay una operación activa en el servidor.</p>}
      {errorLista && <p className="flota-mensaje flota-error" role="alert" style={{ margin: 16 }}>{errorLista}</p>}
      {operacion && filas.length === 0 && !errorLista
        ? <p className="vacio" style={{ margin: 16 }}>No hay bloqueos registrados. Use «Registrar bloqueo» o «Carga masiva».</p>
        : filas.length > 0 && <div className="tabla-wrap"><table>
          <thead><tr><th>Inicio</th><th>Fin</th><th>Nodos</th><th>Recorrido</th><th>Situación</th></tr></thead>
          <tbody>{filas.map((b, i) => {
            const [texto, color] = SITUACION[situacionDelBloqueo(b, operacion?.reloj)];
            const nodos = b.nodos || [];
            return <tr key={`${b.inicio}-${i}`}>
              <td>{fecha(b.inicio)}</td><td>{fecha(b.fin)}</td><td>{numero(nodos.length)}</td>
              <td>{nodos.length ? `(${nodos[0].x}, ${nodos[0].y}) → (${nodos[nodos.length - 1].x}, ${nodos[nodos.length - 1].y})` : '—'}</td>
              <td><span className={`pill ${color}`}>{texto}</span></td>
            </tr>;
          })}</tbody>
        </table></div>}
    </div>}
  </>;
}
