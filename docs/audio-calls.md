# Porch audio calls

Porch supports one-to-one audio calls, calls started from a group chat, and adding mutual friends to an ongoing call. The first version supports up to four people, including outstanding invitations. A group caller chooses up to three members to ring. Inviting a friend gives them access to the call only.

## Behavior and privacy

- The database checks the active profile, chat membership, message requests, message privacy, blocks, restrictions and ignored chats. Participants can join only through an invitation. A profile can join one call at a time. Group invitations obey the other profile's message privacy.
- A person must start or accept on the current device before the app opens the microphone. Porch captures mono audio and requests no camera access. Calls include mute and leave controls. Android also has a speaker switch.
- Keep the call screen open. Leaving it, locking the phone or hiding the web tab ends that device's participation. Other participants can continue. Expired invitations and abandoned participants are excluded by the server. Switching between Wi-Fi and cellular may require redialing.
- WebRTC encrypts audio in transit. Porch sends invitations and connection descriptions through Supabase. Audio goes directly between devices when possible, or through a configured TURN relay. Porch does not record call audio. Connection details are restricted to the paired participants and cleared on leave or by the scheduled cleanup. Short-lived call records expire after a day.
- The four-person mesh reuses a single microphone capture on each device. It prefers Opus, asks for mono and discontinuous transmission, and targets a 24 kbps sender bitrate where supported. The app exchanges a single offer and answer per peer and omits connection descriptions from steady-state checks. Cellular still uses one upload and one download per connected peer.

## Decisions before release

1. **TURN provider and budget.** Direct calls are possible on compatible networks without a relay. Reliable calls between many cellular carriers and Wi-Fi networks need TURN. Choose an existing coturn-compatible relay or approve a provider and budget first. The included endpoint issues temporary TURN REST credentials. A provider with a custom token API needs an adapter. Agree on relay traffic limits before enabling it.
2. **Direct or relay-only.** Direct connections can expose network addresses to the people in the call and use less relay bandwidth. Relay-only mode hides peer network addresses from other participants and requires TURN for every call.
3. **Call limits and background behavior.** The starting limits are four people, a 45-second invitation, and a one-hour maximum room lifetime. For larger rooms, an audio forwarding server can reduce cellular upload. Background and locked-screen active calls need a separate Android release decision and device testing. This version uses a notification that opens Porch for the user to answer on screen.

## Release steps for later

1. Start with the [rollout for migrations 040–046](/workspace/porch-production-rollout.md) if those changes are still pending. Enable Supabase Cron before applying [047 audio calls](/workspace/porch/supabase/migrations/047_audio_calls.sql) in SQL Editor. Verify that the active Cron job **porch-clean-up-audio-calls** succeeds. If Cron was enabled afterward, rerun 047 to register the job. The job removes expired connection descriptions and call records.
2. When a relay has been approved, configure **PORCH_CALL_TURN_URLS** and **PORCH_CALL_TURN_SECRET** on the Supabase server. The URLs can contain comma-separated TURN endpoints. **PORCH_CALL_STUN_URLS** is optional. Set **PORCH_CALL_RELAY_ONLY** to **true** only if all calls must use the relay. Keep the shared secret in Supabase secrets. Clients receive temporary credentials after joining a room with another participant.
3. Deploy **call-ice** with its normal JWT verification. Deploy the updated **push** function with the repository's existing webhook authentication. Add an **INSERT** Database Webhook for **public.audio_call_members** targeting **push**, using the same **x-webhook-secret** as the other Porch webhooks. The Android alert follows existing message notification preferences and respects ignored chats and chat mute.
4. Test with the signed branch Android build and disposable accounts. A TURN relay, credential, webhook, and release are still required from the owner for a production launch.

## Device verification

- Use Android-to-Android, Android-to-web and web-to-web pairs on the same Wi-Fi network, then across different Wi-Fi networks and from cellular to Wi-Fi. Verify both directions of audio and mute. With the relay configured, repeat on networks that block UDP and record which relay transports work.
- Test Android speaker, earpiece, Bluetooth and wired headsets, along with another app taking audio focus. Test microphone denial, notification denial, opening a fresh notification while Porch is closed, leaving the screen, locking the device, and switching profiles.
- Start a group-chat call, answer on two devices, invite a mutual friend who is outside the chat, and confirm the friend can talk without being able to read the group. Test decline, missed invitations, the four-person limit, adding someone after a participant leaves, host departure while two others stay connected, and reconnection or redial after network changes.
- Measure actual cellular traffic on one-to-one and four-person calls with the approved relay, then decide whether the starting limits suit Porch's audience.

## Cloud checks

SQL tests cover direct calls, group invitations, friend guests, access restrictions, the room cap, state transitions and private per-peer connection descriptions. JavaScript tests cover audio-only capture, the Opus cap, a shared microphone, an invitation that does not open the mic, and late permission results after leaving. A real WebRTC smoke test in managed Chromium reached ICE gathering. The cloud browser's managed policy disables non-proxied UDP, and it produced no usable ICE candidates with no relay configured. End-to-end audio on phones and production relay performance still need device testing.
