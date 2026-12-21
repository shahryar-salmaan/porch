# Porch UI/UX 2.0 — expanded roadmap

All items below are candidates approved for development, not claims of missing or completed functionality. Audit main and open PRs on both platforms before implementing. Follow AGENTS.md. Keep Android and web parity where applicable, profile isolation, RLS, localization, low-end performance and branding. Use tested PR bundles; never merge yourself.

## 1. Security and trust
- [ ] Suspicious login alerts, registration abuse monitoring, anti-spam challenges
- [ ] MFA recovery codes, structured reporting, report status, suspension appeals
- [ ] Scam link warnings, message request filters, moderation with human review

## 2. Design and native experience
- [ ] Shared design tokens, reusable components, responsive layouts, accessible focus and motion
- [ ] Predictive back, edge-to-edge, haptics, shared-element transitions, scroll restoration
- [ ] Widgets, Android share integration, shortcuts, biometric lock, tablet/foldable layouts
- [ ] Notification grouping, adaptive refresh rate where supported

## 3. Messaging
- [ ] Voice messages and playback speed, voice/video calls
- [ ] Forwarding, pinned messages/conversations, archives, unread filters, in-chat search
- [ ] Shared media/files, swipe to reply, scheduled messages, translation
- [ ] Disappearing messages, failed message retry queue, conversation themes, nicknames, unread separators

## 4. Feed and posts
- [ ] Profile-scoped drafts, bookmarks and collections, multiple photos, carousels, video
- [ ] Polls, hide/show less, mute, edit history, hashtags/trends, scheduled posts
- [ ] Image descriptions, safe link previews, feed preferences

## 5. Performance and offline
- [ ] Data saver, adaptive image quality, compression, permitted offline cache, reconnection
- [ ] Background uploads, progress/cancellation, low-memory optimization, virtualized lists
- [ ] Cache controls, battery saver compatibility, network indicators

## 6. Profiles and personalization
- [ ] Accent colors, profile links, pinned posts, previews, QR sharing, navigation customization
- [ ] Font sizes, chat wallpapers, notification sounds, compact layouts, completion indicators

## 7. Mini apps
- [ ] Expense tracker, notes, tasks, calendar, habit tracker, calculator
- [ ] Weather, prayer times, news reader, chess, personal file storage, bookmarks manager

## 8. Creator/developer tools and QA
- [ ] Audit creator and developer workflows, permissions and documentation
- [ ] Test web build, Android compile and unit tests, accessibility, low-end devices, slow networks, profile switching, security and migrations for each bundle

## Acceptance
Do not mark items complete until implementation and relevant tests are verified. Document any SQL migrations, infrastructure costs, external service requirements and platform limitations before release. Private content must not leak through caches, notifications, drafts, or profile switching. Do not persist private data indiscriminately.
