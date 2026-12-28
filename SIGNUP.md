# Porch signup rollout

The two owner actions are separate. Applying the email design replaces only the confirmation and recovery templates and subjects. The switch changes Supabase Auth's email confirmation requirement for future signups. It never verifies old addresses, revokes sessions, disables password reset, or switches automatically at a quota threshold.

## Before release

1. Apply `supabase/migrations/169_signup_policy.sql` and `supabase/migrations/170_google_onboarding.sql` in order. Keep the existing Before User Created hook on `public.porch_require_google_signup` (migration 053). Verify the hook in Auth → Hooks before enabling Google. Do not apply the obsolete migrations in PR #53.
2. Create a project-restricted fine-grained Supabase token with only `auth_config_read` and `auth_config_write`. Save it in Supabase Edge Function secrets as `PORCH_AUTH_CONFIG_TOKEN`. It can change sensitive Auth settings. Use a short expiry, rotate it and keep it out of client builds, chat and logs. If fine-grained tokens are unavailable, use the dashboard manually and leave the in-app control unavailable. Never reuse the CI token. All functions in the project share secrets, so review any new functions before deployment.
3. Merge after checks. Confirm the signup-policy Edge Function deployed. Existing SMTP credentials stay in Supabase Auth. Save a copy of the previous templates in the dashboard if you want to restore them later.
4. Owner → Settings → Security → Apply Porch email design. Confirm with your authenticator. Check the rendered emails in Auth → Email and test delivery with disposable accounts. The logo is the public Porch app icon. To use exactly six digits, check the project's email OTP length in Auth. This is a project-wide setting shared with recovery. The clients accept 6–10 digits to avoid silently weakening longer codes.
5. Enable Require email confirmation only when ready. Test signup, wrong/expired codes, resend after 60 seconds, the link on older builds, adding a second account, and a recovery link. Check the live Resend usage first. The free quota counts messages including retries and password resets. Leave room for recovery. If a signup is already pending, use the latest code or link. Switching off does not retroactively confirm accounts.

## Continue with Google

Use the existing Google Cloud project if one is configured. Use only basic identity scopes (openid, email and profile). No People API or age/birthday access. The 18+ agreement is self-declared.

1. Set the web OAuth client's allowed origin to https://porch.bd and callback to https://lxwgiakafnutzsfbuyay.supabase.co/auth/v1/callback. Allow the Porch site URL in Supabase redirects.
2. Register the Android OAuth app for com.porch.app and its actual signing SHA-1. Put the **web** client ID in the GitHub Actions variable GOOGLE_WEB_CLIENT_ID before building the APK. Never put the client secret in a build.
3. Configure Supabase Auth → Providers → Google with the web client ID and secret. Keep nonce verification on. Verify the hook and test on staging before enabling production. Review legacy unverified email accounts before enabling email-based automatic identity linking. Turning on confirmation does not prove those addresses.
4. On web and Android, test a new Google user, cancellation, an existing Google user, a previously registered email, incomplete terms and paused signups. Google is shown on the signed-out screens only when the provider is enabled. Android also requires its client ID. New users choose a name and username and accept the current terms before profile creation.

## Recovery

If the switch cannot read back the setting, check Auth → Sign In / Providers → Confirm email before trying again. An unavailable control never implies verification is off. Disable Google separately in Providers if needed. Restore previous templates in Auth → Email. Revoking the dedicated token disables the in-app setting without changing the last saved policy.
