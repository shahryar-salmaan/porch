// Supabase renders these variables and sends through the existing Resend SMTP connection.
function card(title, intro, action, extra, warning) {
  return `<!doctype html><html lang="en"><body style="margin:0;background:#faf7f2;color:#29231f;font-family:Arial,sans-serif">
<table role="presentation" width="100%" cellpadding="0" cellspacing="0"><tr><td align="center" style="padding:32px 12px">
<table role="presentation" width="100%" style="max-width:480px;background:#fff;border:1px solid #eee5dc;border-radius:22px"><tr><td style="padding:32px">
<img src="https://porch.bd/icon-192.png" width="48" height="48" alt="Porch" style="vertical-align:middle;border-radius:12px">
<strong style="font-size:24px;vertical-align:middle">&nbsp; porch<span style="color:#d9692b">.</span></strong>
<h1 style="font-size:24px;line-height:1.25;margin:30px 0 12px">${title}</h1>
<p style="font-size:16px;line-height:1.55">${intro}</p>
${extra}
<a href="{{ .ConfirmationURL }}" style="display:inline-block;background:#ad4311;color:#fff;font-weight:bold;text-decoration:none;padding:15px 22px;border-radius:12px">${action}</a>
<p style="font-size:14px;line-height:1.6;color:#64574e;margin:26px 0 0">${warning}</p>
<p style="border-top:1px solid #eee5dc;margin:24px 0 0;padding-top:18px;color:#75665c;font-size:13px">Porch &nbsp; · &nbsp; porch.bd</p>
</td></tr></table></td></tr></table></body></html>`;
}

export const branding = {
  mailer_subjects_confirmation: 'Confirm your email for Porch',
  mailer_templates_confirmation_content: card('Welcome to Porch', 'Enter this code in Porch to finish creating your account.',
    'Confirm my email',
    '<div style="padding:18px;text-align:center;background:#fff3e9;color:#893708;font:bold 30px monospace;letter-spacing:4px;border-radius:12px">{{ .Token }}</div><p>Or confirm here instead.</p>',
    'Use the code or button once. Never share either with anyone, including Porch staff. If you didn’t create this account, ignore this email.'),
  mailer_subjects_recovery: 'Reset your Porch password',
  mailer_templates_recovery_content: card('Choose a new password', 'We received a request to reset your Porch password. Use the button below to choose a new one.',
    'Reset my password', '', 'Keep this link private. If you didn’t request a reset, ignore this email. Your password will stay the same.'),
};
