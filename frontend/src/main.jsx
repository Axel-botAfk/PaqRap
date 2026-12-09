import React from 'react';
import { createRoot } from 'react-dom/client';
import { precargarParametros } from './parametros.js';
import './styles.css';
import './interfazMapa.css';

// Las dimensiones del mapa (y los atributos de las averías) son parámetros del sistema que guarda
// el servidor. Se consultan una sola vez antes de cargar la aplicación, porque `mapa.js` las lee
// al evaluarse; si el servidor no responde, arranca con los valores del caso.
async function iniciar() {
  await precargarParametros();
  const { default: App } = await import('./App.jsx');
  createRoot(document.getElementById('root')).render(
    <React.StrictMode>
      <App />
    </React.StrictMode>
  );
}

iniciar();
