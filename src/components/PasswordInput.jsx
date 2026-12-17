import { useState } from 'react';
import { useT } from '../lib/i18n.jsx';

// A password box with a "show / hide" button. Showing or hiding never clears
// what was typed, and the browser still offers to save the password.
export default function PasswordInput({ value, onChange, autoComplete = 'current-password', placeholder, minLength, required, id }) {
  const t = useT();
  const [visible, setVisible] = useState(false);
  return (
    <div className="password-box">
      <input
        id={id}
        type={visible ? 'text' : 'password'}
        value={value}
        onChange={onChange}
        autoComplete={autoComplete}
        placeholder={placeholder}
        minLength={minLength}
        required={required}
        autoCapitalize="none"
        autoCorrect="off"
        spellCheck={false}
      />
      <button
        type="button"
        className="password-toggle"
        onClick={() => setVisible((v) => !v)}
        aria-label={visible ? t('hidePassword') : t('showPassword')}
        aria-pressed={visible}
        title={visible ? t('hidePassword') : t('showPassword')}
      >
        {visible ? (
          <svg viewBox="0 0 24 24" width="20" height="20" aria-hidden="true"><path fill="currentColor" d="M2.1 3.5 3.5 2.1l18.4 18.4-1.4 1.4-3.2-3.2A11 11 0 0 1 12 20C6.5 20 2.7 16.3 1 12c.8-2 2.1-3.8 3.8-5.2L2.1 3.5Zm6 6A4 4 0 0 0 14.5 16l-1.6-1.6a2 2 0 0 1-2.8-2.8L8.1 9.5ZM12 4c5.5 0 9.3 3.7 11 8a12.6 12.6 0 0 1-3.4 4.8l-2.9-2.9A4 4 0 0 0 11.1 8.3L8.8 6A11 11 0 0 1 12 4Z"/></svg>
        ) : (
          <svg viewBox="0 0 24 24" width="20" height="20" aria-hidden="true"><path fill="currentColor" d="M12 4c5.5 0 9.3 3.7 11 8-1.7 4.3-5.5 8-11 8S2.7 16.3 1 12c1.7-4.3 5.5-8 11-8Zm0 3a5 5 0 1 0 0 10 5 5 0 0 0 0-10Zm0 2.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5Z"/></svg>
        )}
      </button>
    </div>
  );
}
