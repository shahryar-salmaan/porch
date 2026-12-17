import { createRoot } from 'react-dom/client';
import App from './App.jsx';
import { applyTheme } from './lib/theme.js';
import './styles.css';

// StrictMode is left off on purpose: in development it starts every effect
// twice, which makes the live-status channel join twice and fail.
applyTheme();
createRoot(document.getElementById('root')).render(<App />);
