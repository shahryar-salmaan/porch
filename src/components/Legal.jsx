import { APP } from '../config.js';
import { useT } from '../lib/i18n.jsx';

function RecoveryText({ name }) { const t = useT(); return <li>{t(name)}</li>; }

// Terms of Service and Privacy Policy. Plain words on purpose.
// When you change either one in a way that matters, bump TERMS_VERSION (src/config.js) and
// the date: new accounts record which version they agreed to.
const UPDATED = '2 January 2027';

function Page({ title, signedIn, children }) {
  const t = useT();
  return (
    <article className="legal card">
      {!signedIn && <p><a href="#/">← {t('back')}</a></p>}
      <h1>{title}</h1>
      <p className="muted small">{t('legalUpdated', { date: UPDATED })}</p>
      {children}
    </article>
  );
}

export function Terms({ signedIn }) {
  const app = APP.name;
  return (
    <Page title={`${app} Terms of Service`} signedIn={signedIn}>
      <p>
        These terms are the agreement between you and {app}. By creating an account or using {app} on the website or the
        Android app, you agree to them. If you don't agree, please don't use {app}.
      </p>

      <h2>1. Who can use {app}</h2>
      <ul>
        <li>You must be at least 18 years old.</li>
        <li>One person, one account. You may add extra profiles and pages inside your account, but each must follow these terms.</li>
        <RecoveryText name="resetTerm" />
        <li>Give true information when you sign up, and keep your password to yourself. You are responsible for what happens on your account.</li>
        <li>If we have banned you, you may not make a new account.</li>
      </ul>

      <h2>2. What you must not do</h2>
      <ul>
        <li>Harass, threaten, bully or impersonate anyone, or share someone's private information without permission.</li>
        <li>Post hate speech, violent threats, sexual content involving minors, sexual content without consent, or anything illegal in Bangladesh.</li>
        <li>Scam people, spam, sell fake goods, or spread false information meant to harm or mislead.</li>
        <li>Upload things you don't have the right to share (other people's photos, music, or work).</li>
        <li>Try to break into accounts, get around blocks or bans, collect other people's data, or disrupt {app} with bots or attacks.</li>
        <li>Take a username meant to look like {app}, its team or somebody else. Some usernames can't be taken, there are limits on how often names can change, and we can change a username that breaks these terms.</li>
      </ul>

      <h2>3. Your content</h2>
      <p>
        What you post stays yours. You give {app} permission to store it, show it to the people you chose, and make the copies
        needed to run the service (for example, smaller versions of photos). When you delete something, we remove it from {app},
        though copies may stay in backups for a short time and in reports that were made about it. If our team removes a post or comment, a copy is kept for
        30 days so a mistake can be put right.
      </p>

      <h2>4. Keeping {app} safe</h2>
      <p>
        We can remove content, limit features (messages, comments or posts), suspend or ban accounts that break these terms or the law, or that put people at
        risk. Where we can, we tell you why.
      </p>
      <p>
        <strong>Corrections.</strong> The owner of {app} can also correct a post, comment, profile, page or group that breaks these
        rules, for example to take out a slur or a fake name. You get a notice that says what changed, a post's earlier text
        stays in its edit history marked as changed by {app}, and every correction is recorded in the audit log. Private chats are never edited.
      </p>
      <p>
        <strong>Private messages.</strong> Your chats are private. Other people, and {app}'s moderators and admins, cannot read them. Staff only
        see a message when someone in the chat reports it.
      </p>
      <p>
        <strong>Safety reviews.</strong> To protect our community and meet legal obligations, the owner of {app} may, in exceptional cases, review an account,
        including its chats. Every review is documented and carried out without separate notice. Details are in the <a href="#/privacy">Privacy Policy</a>.
      </p>
      <p>The owner may also correct or remove content for support, safety and maintenance. This is recorded. {app} never signs in as you or writes in your name.</p>
      <p>We may share information with the police or courts when Bangladeshi law requires it, or to protect someone from serious harm.</p>

      <h2>5. Verification and pages</h2>
      <p>There are two ways to get a verified tick:</p>
      <ul>
        <li><strong>With a link that shows who you are:</strong> for creators, public figures, businesses and other people known for their work (blue), news and media (red), organizations such as charities, schools and clubs (purple), and government offices and officials (grey). Our team may message you on {app} about your request; they never ask for a password, code, money or your ID in a chat. (Gold is for {app}'s own official accounts.)</li>
        <li><strong>With an official ID (green):</strong> for anyone who wants to show they are really who they say. You apply with an official ID, such as a government ID, or the owner of {app} checks it with you directly, for example in person. It means that we compared the ID with your profile. It doesn't mean that we recommend you or vouch for what you post.</li>
      </ul>
      <p><strong>Company logos:</strong> a page with a tick can invite the people who work there. If you say yes, its logo stands beside your name, and you can leave any time. The logo means that the company says you are on its team; {app} checks the company, not each person. The {app} logo shows that someone is on our own team. Don't invite people who don't work with you. Logos are free, and we can remove one that is misused.</p>
      <p>
        Send only your own, real ID, and only through Settings → Verification; {app} never asks for it in a chat or by email. The privacy policy says who can see it and when it is
        deleted. Ticks are given at our discretion. We recheck them from time to time, also when you change your name, and can remove one that
        doesn't fit any more, was given by mistake or is misused. We tell you if a recheck removes yours, and you can apply again. Ticks are never sold.
      </p>

      <p>
        <strong>Porch coins.</strong> Coins are points for use inside {app}. They are not money: they can't be bought, sold, exchanged
        or cashed out, and have no value outside {app}. You can collect some, send them, give them to posts, or use them in the coin shop for
        looks such as picture frames; what you spend there can't be turned back into coins. We can correct mistakes, take back misused coins, or change or end coins.
        Selling, buying or trading coins for money, gifts or favours, inside or outside {app}, is not allowed: we can remove the coins and suspend or ban the accounts.
      </p>
      <p>
        <strong>Coin matches.</strong> In some games two players, friends or people matched by {app}, can each choose to put in the same number of coins, and the winner gets them. Both have to agree
        before the first move, or say beforehand how many coins they want to play with. A draw or a cancelled game gives everyone their own coins back; whoever stops playing can lose them. There can be limits for each match and each day. {app} takes no part of them. Playing for
        money or anything else of value is not allowed on {app}.
      </p>

      <p>
        <strong>Ads.</strong> {app} shows no ads today. To pay for running {app}, we may show ads or sponsored posts later. They will always be marked as ads. We may
        choose them by general things, as the <a href="#/privacy">Privacy Policy</a> explains, and we will tell you in the app before they start. Ads must follow these terms and the law.
      </p>

      <h2>6. The app and updates</h2>
      <p>
        The Android app is offered as a download from our website. It can tell you when a new version is out; it never installs
        anything without you agreeing on your phone.
      </p>

      <h2>7. No guarantees</h2>
      <p>
        {app} is a young service run by a small team. We work hard to keep it running and safe, but we provide it "as is" and
        can't promise it will always be available or free of mistakes. As far as the law allows, we are not responsible for
        what other people post or for losses caused by using {app}.
      </p>

      <h2>8. Leaving</h2>
      <p>
        You can delete your account at any time in Settings → Account. This removes your profiles, posts and photos.
      </p>

      <h2>9. Changes</h2>
      <p>
        {app} is still growing, so we may update these terms from time to time. The date at the top shows the latest version. Using {app}
        after an update means you accept the new terms.
      </p>

      <h2>10. Contact</h2>
      <p>Questions or complaints: message the official <a href="#/u/porch">@porch</a> page, or report something from its ⋯ menu.</p>
    </Page>
  );
}

export function Privacy({ signedIn }) {
  const app = APP.name;
  return (
    <Page title={`${app} Privacy Policy`} signedIn={signedIn}>
      <p>This explains what {app} collects, why, and the choices you have.</p>

      <h2>What we collect</h2>
      <ul>
        <RecoveryText name="resetPrivacy" />
        <li><strong>Account:</strong> your email address, password (stored scrambled, we can't read it), and your date of agreeing to the terms.</li>
        <li><strong>Profile:</strong> name, @username, photo, cover, bio, and any About details you add (school, work, city, birthday, gender, pronouns, languages, social links…). If you take the personality, brain or EQ test, only the result and its date are saved, never your answers; it shows as a badge to the people you choose. Earlier results stay, for you alone, so you can see how you change; you can delete them. You choose who sees each About item; your birth year stays hidden unless you choose to show it. After you change your username, the old one still leads to you in mentions and links until somebody else takes it, which nobody can for a while, so they can't pretend to be you. Earlier versions of an edited post are kept with the post, and anyone who can see the post can see them.</li>
        <li>When two people follow each other, they become friends. Unfollowing ends that friendship. We remember unfollows to keep those people out of your For You feed until you follow again.</li>
        <li><strong>What you share:</strong> posts, comments, reactions, stories, chats, photos, videos and voice messages.</li>
        <li><strong>Voice calls:</strong> calls are encrypted between the two devices and never recorded. The sound travels through Cloudflare, so neither person sees where the other is connected. A line in the chat keeps when you called and how long; other details of the call are deleted after a day or so.</li>
        <li><strong>Videos are temporary:</strong> each video is deleted by itself on its last day, and earlier if you delete the post or message, or if {app} needs the room. A video on a post shows that day; unless {app} says otherwise when you share it, videos stay 90 days on posts, 30 days in chats and 24 hours in stories. The cover picture and your words stay. Videos are not in backups.</li>
        <li><strong>Activity you turn on:</strong> online status and "what you're doing" only if you switch them on in Settings.</li>
        <li><strong>Disappearing messages:</strong> a chat can set a timer for new text, starting when it is sent. Expired messages are hidden and their text is cleared from the conversation. Messages reported before expiry may be retained as safety evidence. Recipients can still copy or screenshot text, and backups can retain copies under their normal retention schedule.</li>
        <li><strong>Ignored chats:</strong> we remember which chats each profile ignores so we can put them in a separate inbox and silence their alerts.</li>
        <li><strong>Saved posts:</strong> we store which posts each profile saves so it can open them again. Your list is private and only includes posts that profile can still see.</li>
        <li><strong>Verification:</strong> if you apply for a verified tick, what you write, your link and our decision. For the ID tick, also one or two photos of an official ID, and only if you choose to apply. They are kept apart from other photos, where only you and the owner of {app} can open them, never moderators, admins or other people. The owner needs a fresh security code, and each opening is recorded. We use them only to check that it's you, and delete them before we answer your request, or when you take it back or delete your account. Afterwards we keep only that you were checked, not the ID or its number. You can cover the ID number.</li>
        <li><strong>When and how long you use {app}:</strong> when your app was last open, and how many minutes a day it is open (kept until you delete your account). Other people see when you were active only if your settings let them, and never how long. Staff see totals. The owner of {app} can also see who is active and how much each account uses {app} (time, how many posts, comments and messages, and how many calls and how long), to run it, spot misuse, and decide on things like staff roles and thank-you coins. Choosing Invisible, or letting no one see your status, hides it from other people, not from the owner.</li>
        <li><strong>Feed use:</strong> which posts appeared on your screen and for how long, and how many minutes a day you spend in the feed. We use this only to choose what "For you" shows (for example, to move posts you've already seen down or leave them out) and as totals for running {app}. If you say Interested or Not interested about a post, we keep that answer for the same reason; it counts for 90 days. No one else can see your list or your answers.</li>
        <li><strong>Roughly where you are:</strong> the country, region and city that your internet connection seems to come from, checked about once a week. It is a guess and can be wrong. It never comes from your phone's position (GPS), and we don't keep the internet address for this. Only the latest one is kept.</li>
        <li><strong>Gender:</strong> only if you tell us, and you can choose "Prefer not to say", change it or take it away in Edit profile, where you also choose who sees it. If you told us before it could be on a profile, that answer is only counted in our totals.</li>
        <li><strong>Totals:</strong> we count things like country, city, age group, gender, language, app and what people use, to understand who {app} is for and make it better. The owner of {app} sees these as numbers, not as a list of people.</li>
        <li><strong>Limits and appeals:</strong> if we limit, suspend or ban an account, we keep what was decided, why and by whom, and your appeal with our answer. You see the reason and can appeal once for each decision, from the line at the top of Home. Only the owner and the staff who answer appeals can read them. They are deleted with your account.</li>
        <li><strong>Problem reports:</strong> what you write in "Report a problem", the screenshots you add, and your app version and device. If the Android app closes unexpectedly, it asks before sending the technical details of what failed. Only you, the owner and the staff who answer reports can see them. They are kept until we delete the report or you delete your account.</li>
        <li><strong>Removed posts and comments:</strong> when our team removes one, a copy is kept for 30 days, only so the owner of {app} can put it back if it was a mistake.</li>
        <li><strong>Technical:</strong> a notification token for your phone, the app version, the kind of phone or browser and its language, and basic logs needed to keep the service secure.</li>
        <li><strong>Mini apps (Notes, Tasks, Calendar, Wallet, Streaks):</strong> what you write in them, kept in our database so it is there on the website and on a new phone, and also on your phone by the Android app so it works offline. The website keeps no copy in your browser. For Streaks, that is what you are quitting, when you started, relapses and check-ins with any notes, mood and urge levels you add. For the Wallet, that includes bills, savings goals, and money you lent or borrowed with the names you write; those people aren't told. Other people can't see it, and moderators and admins cannot read it. If you made a bot, you can let it use your Notes, Tasks, Calendar or Wallet, each with a switch of its own that is off at first (Settings, Developer). What it reads then goes to where you run that bot, and to an AI service if it uses one. In the same way you can let it hear the voice messages you send it in your own chat with it, or in a group as an answer to one of its messages. Notes, Tasks, Calendar and Wallet can be part of a safety review (see below). Streaks is never shown to anyone but you, and its reminders never say what you are quitting. Prayer-time settings stay on your phone or in your browser.</li>
        <li><strong>Browser (Android app):</strong> your history, bookmarks, tabs, saved passwords and the sign-ins of websites stay on your phone. If you turn on "The same on all your phones", they are also kept in our database so your other phones have them, but they are locked on your phone first with a six-digit code you choose (or a longer password, if you chose one earlier). The code itself never reaches us, we can't tell you what it was, and after five wrong codes there is an hour's wait. We do not open what is locked. A six-digit code is short, though, so it does not protect as strongly as a long password if someone broke into our servers. We can see only how many locked pieces there are, how big they are and when they change. Turning it off deletes them from our database. Websites you open, and the search engine you choose, see your visit as in any other browser, Google Safe Browsing helps to warn you of dangerous pages, and the ad blocker works on your phone. Pages you save, and what you hide on a site, stay on your phone too. If you choose Translate, Google translates the page and sees its address. Private tabs aren't kept.</li>
        <li><strong>QR codes and sharing (Android app):</strong> codes are read on your phone by Google's scanner, and {app} gets only what the code says. What you share into {app} from another app is sent only where you choose to put it.</li>
        <li><strong>Trip alarm (Android app):</strong> if you use it, your phone works out by itself how far your stop is, and only while an alarm is on or its screen is open. If you allow the location "all the time", it is used for one thing: going on with an alarm you started when your phone has closed the app. Your location, your stops and the places you search in the app's own list stay on your phone and are never sent to {app}. The map pictures come from OpenStreetMap, which can see your internet address and which part of the map you look at, and "Search online" uses the place search built into your phone (usually Google's).</li>
        <li><strong>Songs on notes, posts and stories:</strong> when you look for a song, your device asks Apple (iTunes) directly, and when a song is shown or played, its cover and a short preview come straight from Apple. Apple then sees your internet address and what you searched for, but not who you are on Porch. We keep only which song you chose, never the sound.</li>
        <li><strong>Location on a post:</strong> only the place name you pick or write is added, never your real position. The search uses a list inside the app; "Search online" (Android) works as above.</li>
        <li><strong>Bots:</strong> some accounts are run by programs that people make; "bot" is at the end of their username. A bot in a chat gets the messages, reactions and names in that chat from when it was added, and what people pick in its own polls. A bot is told who follows it, and can follow its maker, its followers and people it shares a chat with. If you write its @username in a post or comment, or answer it there, it gets that post and its comments. A bot our team allowed to read public posts can also look somebody up and sees what you show to everyone on your profile, never your birthday or gender. What happens to it then is up to the person who made the bot, so don't tell a bot anything private. It never gets chats it isn't in. We count how much each bot does and pause one that does too much; staff see those numbers, not what it reads or writes in chats.</li>
        <li><strong>Games with friends:</strong> the board, moves and result of each game, seen only by the players. In a quick match you play with someone you may not know: they see your name and picture, and you can send each other only ready-made lines, of which the last one is kept with the game. Games against the phone stay on your phone.</li>
        <li><strong>Your phone's photos (Android app):</strong> if you allow it, a chat shows the photos and videos on your phone so you can choose. They are read on your phone only; just the ones you send leave it.</li>
        <li><strong>Photos from your chats:</strong> kept for a while on the phone or in the browser you saw them with, so they don't have to be downloaded again. In a browser that is a week at most, and signing out removes them.</li>
        <li><strong>More than one account on a device:</strong> if you add another account, both sign-ins are kept on that phone or in that browser only, so you can switch without a password. {app} is not told which accounts are kept together. Removing an account there, or signing out of it, deletes its sign-in from the device.</li>
        <li><strong>Friendship streaks:</strong> for one-to-one chats, the days on which each of you sent a message (not what you wrote), to count days in a row. Only the two of you see it.</li>
        <li><strong>Stickers and pinned chats:</strong> stickers you make are pictures in your public photos folder (anyone with the link can open one, like a profile photo); your sticker collection, your favourite stickers and the chats you pin are private to you. The stickers you used lately are remembered only on your device.</li>
        <li><strong>Stories:</strong> deleted 24 hours after you share them, with their picture or video, usually within a few hours. Replies in chats stay, without the picture. Backups can hold the pictures for up to 30 days more. Stories in a highlight stay, but not their videos.</li>
        <li><strong>Story highlights:</strong> stories you choose to keep on your profile after 24 hours. Each one is still shown only to the people it was first shared with, and you can remove it any time.</li>
        <li><strong>Link previews:</strong> when a post or message has a web link, our server reads that page's title, short description and picture once and keeps them, so the link can show a preview card. We note who asked for a new page (kept one day) to stop anyone overusing this. The preview picture loads from the linked website, which can then see your internet address, as when you open any link.</li>
        <li><strong>Muted words:</strong> words you choose to mute, so posts and comments with them are folded away for you. Only you can see the list.</li>
        <li><strong>Close friends list:</strong> the people you put on your Close friends list for stories. Only you can see the list; people on it can tell only because they see stories you share with Close friends.</li>
        <li><strong>Story views and reactions:</strong> who has seen your story and what they reacted with. The person whose story it is sees both; other viewers don't. You can take a reaction back.</li>
        <li><strong>Porch coins:</strong> how many you have, who you sent them to, got them from or played a Coin match with, and the note. Only you and the other person see it. When you give coins to a post, its writer sees that it was you, and everyone who can see the post sees the total; what you wear from the coin shop (frames, name styles, profile themes and effects) shows to everyone who can see your profile, and a friend you give something to sees that it was from you; the owner of {app} can see how many coins each profile has, and {app} can check it to fix mistakes or misuse.</li>
        <li><strong>Collecting coins:</strong> which daily coins, quests and gifts your account has collected, so each counts once. How far you are is worked out when you open the Coins page from what is on {app} already, such as comments, games you finished, or that you and a friend both wrote in your chat; never from what you wrote. Other people don't see it, and the team sees only totals.</li>
        <li><strong>Poll votes:</strong> which choice you picked in a poll. Other people, including the person who made the poll, see only the totals, never who voted for what. Polls in chats are different: everyone in the chat sees who picked what.</li>
        <li><strong>Sign-up network:</strong> when an account is created we keep the internet address it came from (for IPv6, only the first part that identifies the connection) for 24 hours, to limit how many accounts one network can create and stop spam sign-ups. It is then deleted.</li>
      </ul>
      <p>We do not collect your contacts, your exact location, screen contents or microphone in the background, and we don't sell your data.</p>

      <h2>Ads</h2>
      <p>
        {app} shows no ads today and gives nothing to advertisers. We may show ads later, to pay for running {app}. If we do, we may choose which ads you see by general things: your country and
        city, age group, gender if you told us, language, and which public posts, topics and features you use in {app}. We will tell you in the app before this starts and give you a way to turn personalised ads off.
      </p>
      <p>
        We will never use your private chats, calls, Notes, Tasks, Calendar, Wallet, Streaks, ID photos or problem reports for ads, and never sell your data or tell an advertiser who you are.
        Advertisers would see only totals, such as how many people saw an ad.
      </p>

      <h2>Who can see what</h2>
      <ul>
        <li>Posts go to the audience you pick (everyone, friends, a custom list or a group). A private profile shows its posts only to friends and approved followers.</li>
        <li>A group's link (porch.bd/g/ and its name) can be opened by anyone too. It shows the group's name, cover, number of members and, for public groups, what it is about; never who is in it or what they write.</li>
        <li>Members of a group chat can make a secret link to invite people (porch.bd/j/ and a code). Whoever has it sees the chat's name, picture and number of people, and can join, or ask to. Messages are seen only after joining. An admin can stop the link at any time.</li>
        <li>Your public page (porch.bd/@ and your username) can be opened by anyone, also without an account. It shows your name, pictures, bio, number of followers, the style you wear, and only the details and latest posts you share with everyone. It never shows your gender, birthday, relationship, test results, friends, stories or comments. Private profiles have no public page. We ask search engines not to list these pages, and you can turn yours off in Settings → Privacy.</li>
        <li>Chats are seen only by the people in them. A safety review (see below) is the only exception. The owner can also see how many messages an account sends and in how many chats, but not to whom or what they say. A message you forward is marked as forwarded, without saying who wrote it first.</li>
        <li>Moderators see content that has been reported to them. An assistant program run by the Porch team may also read reported posts and comments that everyone can see, and remove them or pause posting and commenting for a day. For this, their words are processed by an AI service. It never gets private messages or the name of the person who reported, its decisions are logged, and a person can review them.</li>
      </ul>

      <h2>Safety reviews</h2>
      <p>
        We respect your privacy, and your chats are private. In exceptional cases concerning safety or legal obligations, the owner of {app} may review an account.
        A review may cover account information, activity, contacts, posts, chats, calls, notifications, settings, Notes, Tasks, Calendar and Wallet. Passwords and Streaks
        are always excluded. Every review requires a documented reason.
      </p>

      <h2>Where it is kept</h2>
      <p>
        {app} uses Supabase (database, sign-in and some files), Cloudflare (photos, videos, voice messages and the way of voice calls) and Google Firebase (phone notifications). Your data may be stored on
        their servers outside Bangladesh. A locked (encrypted) backup may be kept with Cloudflare for up to 30 days, without ID photos. Photos, videos and voice messages from chats are kept in a private place there and open only for people in the chat, or in a safety review. ID photos are never kept with Cloudflare. We keep it while your account exists; deleting your account removes it, except
        what we must keep for safety reports or the law.
      </p>

      <h2>Your choices</h2>
      <ul>
        <li>Change who can follow you, message you or see your status in Settings → Privacy, or make your profile private.</li>
        <li>Turn notifications on or off in Settings → Notifications.</li>
        <li>Get a copy of your data with Settings → Account → Download my data, or delete it all by deleting your account there.</li>
      </ul>

      <h2>Changes</h2>
      <p>{app} is still growing, so we may update this policy when features are added or changed. The date at the top shows the latest version.</p>
    </Page>
  );
}
