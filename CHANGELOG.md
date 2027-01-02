# Changelog

## Unreleased

**Fixes**

- **Back while you move a Quick access tile puts it back where it was**, as in the other lists you can reorder.
  Before, Back showed the page behind the start page, or closed Sofa, and the tile stayed picked up.
- Going to the TV's home screen while moving a tile, then coming back and pressing Right, no longer closes Sofa.
- **Back twice on the start page goes to the TV's home screen**, like the Exit button. Before, Sofa closed onto
  whatever app was open behind it.
- **Sofa Player keeps a site's cookies to that site.** When a video's address redirected to another site, the page's
  cookies could go along. Sofa now follows such an address to its end first. With a Site filter on, it already did.
- **Refuse cookie banners (experimental) no longer keeps a page reloading.** Some sites load again after a refusal
  and ask again. After two refusals on the same page within 30 seconds, Sofa leaves that site's banner to you and
  says so.

## 1.3.3 (2026-12-17)

**Editing bookmarks**

- **Edit a bookmark's name and address.** A bookmark's row has an Edit button (and its long-press menu an Edit
  item) that opens both fields, filled in. The address is read like one typed in the address bar, `example.com`
  included; words that would make a search are refused ("Type a web address, such as example.com"), and so is an
  address another bookmark already has, with the folder it is in. A folder's row keeps Rename.
- **Put bookmarks and folders in your own order.** Reorder picks a row up: ▲▼ carry it a row, Channel+/− or Page
  Up/Down a screen, OK puts it down there and Back puts it back where it was. Folders and bookmarks share one order,
  as in a computer's browser: a bookmark can sit above a folder. The start page's Bookmarks row, the Move to
  folder list, export and settings backup all follow it, and importing a file Sofa saved brings it back in the same
  order.
- **Sort a folder** by name, newest first or oldest first, with Sort at the top of the screen. Folders come first,
  then bookmarks, each in that order. It sorts once, the folder you are in and not the ones inside it; carry a row
  afterwards and the order stays as you left it.
- New bookmarks and folders, and one moved into a folder, go first in it, above its folders too. An import goes
  after what is already there, in the file's order: a computer's browser's folders and bookmarks keep their places
  among each other, and its folders keep the dates they were made (for Sort). Updating keeps the order you had:
  folders A to Z, then bookmarks newest first.
- A row's Move button is now called Move to folder.

**Download codes**

- **Type a Downloader code, press OK, and Sofa opens it.** Some sites and videos give a number of 5 to 8 digits
  instead of a link, often to install an app on a TV. With download codes on, Sofa opens such a number at aftv.news,
  AFTVnews' link service, which sees the code and your IP address and shows ads before it sends you on. Below the
  box, "Search for 12345" still searches for the number, and shorter numbers, such as years, are always searched.
  Off until you choose: Sofa asks once at the next start, and Settings → Download codes changes it. A settings
  backup carries the choice.

**Links to other apps**

- **Click a magnet link and Android asks which app opens it**, so a torrent app on the TV can take it, as it would
  from a phone's browser. Sofa itself is left out of the list.
- **Other links to apps ask first.** A click on a link such as `market://`, `vlc://` or `spotify:` used to say
  "Sofa doesn't open other apps from web pages"; now Sofa asks "This link opens another app. Open it?", with Open in
  another app, Copy link and Cancel, and Cancel has the focus. An ad clicked by mistake gets a question instead of
  a jump into an app or a store.
- Only a link you click goes out. A page that tries to open one by itself is still stopped, and so are links that
  reach into the TV or aim at one app (`file:`, `content:`, `intent:` and `android-app:`); an `intent:` link still
  opens its web page when it has one.

**Site filters**

- **"Unsafe sites" is now "Unsafe and phishing sites"** and blocks phishing too: fake bank, delivery and sign-in
  pages. Next to FMHY's list of fake download sites, the switch turns on three more lists: malware-filter's
  malware list (from URLhaus) and phishing list (from OpenPhish and PhishTank), and CERT Polska's warning list.
  If Unsafe sites was on, the new lists are on too: they download at the next automatic list update, or when you
  turn the row off and on. Off until you choose, like every Site filters category.
- With automatic updates on, the phishing and malware lists are refreshed daily, since those sites come and go
  within days.
- **Drugs** now says plainly that its list is no longer maintained: its authors stopped updating it in 2026.

**Privacy**

- **Two more tracking pixels are blocked**, also without Stronger ad blocking: Twitter's ad pixel on t.co and
  Google's remarketing pixel on google.com. Links on t.co and the rest of Google are not affected.
- **Refuse cookie banners (experimental).** A new switch in Settings, under Stronger ad blocking, off until you turn
  it on: when a site asks about cookies, Sofa answers "Reject" for you in the site's own banner, the way you would
  by hand, and never accepts. A wall that asks you to accept or pay is hidden, with nothing accepted and nothing
  paid. It knows the common consent tools and many single sites; a banner it doesn't know stays. A short notice
  says "Cookie banner refused" once per page. It works in private browsing too, and a settings backup carries the
  switch. With the switch off, pages get nothing of it. Experimental: with it on, each tab uses much more memory,
  which can make browsing less smooth on low-end TVs.

**Fixes**

- **Videos and pages on some sites work again after the filter lists are updated.** Updated hosts lists carry
  empty comment lines, which Sofa read as a rule that blocked every address with a "#" in it: a video's playlist
  could fail to load after half a minute, with ad blocking on and nothing else to see.
- **Ad blocking can no longer freeze a page.** With Stronger ad blocking or a list of your own, some rules made Sofa
  search forever on addresses where a listed name runs on into a longer one (`ads.example.com.au` against
  `ads.example.com`): the page stopped loading, and a pop-up rule of that kind could freeze Sofa.
- **A page can no longer leave on its own through an app link.** An `intent:` link opens its web page only when you
  click it, and that page now passes the pop-up and redirect blocking like any link; before, an ad in a frame could
  send the whole tab to it. A window a page opens loads only web pages, and "Allow once" offers only those.
- **With "D-pad keys" on a page, OK counts as your press again.** Sofa didn't notice it, so after a link that
  opened a window, the next window or button to another site could be blocked as a pop-up.
- A filter list can no longer stall Sofa with a rule written as a regular expression that never finishes, or with
  conditions (`!#if`) nested without end. A regular-expression rule now reads at most the first 2,048 characters
  of an address.
- **The PIN's pause after wrong tries can no longer be skipped by moving the TV's clock forward.** It now counts
  time since the TV started. After the TV restarts, a pause that was still running starts again from the
  beginning. Back pressed right after a correct PIN no longer leaves Settings blank, and the PIN is checked
  without holding up the screen.
- **Site icons follow your history settings.** With "Clear browsing data on exit" or "Keep history: never", the
  icons of sites you visited no longer stay behind as a list of them: Sofa keeps only those of your tiles,
  bookmarks and custom search engine.
- **A download keeps the type you agreed to.** When a site's server names the file itself, Sofa takes that name
  only if it keeps the type of the one you were asked about: "picture.jpg" can no longer arrive as "setup.apk".
  Invisible characters that turn text around are removed from file names, so a name can't show a false type.
- **Turning off Global Privacy Control turns it off in open tabs too.** Their next pages no longer tell sites the
  signal is on; before, only new tabs or a restart of Sofa stopped it. With the setting on, the signal is added
  once per tab instead of again each time you come back to Sofa.
- Importing a bookmarks file made to be slow (thousands of unclosed tags) no longer keeps Sofa busy for good.
- **Custom DNS is harder to misuse from other apps.** The small relay Sofa runs on the TV for Custom DNS no longer
  reaches the TV's own network address, drops a connection that takes over 10 seconds to say where it goes, and
  can no longer take Sofa down when the TV runs short of memory. It now also asks for a password that Sofa makes
  anew each time it starts, so other apps on the TV can't send their traffic through it.
- With Stronger ad blocking, a page at the bare address of a shared hosting domain (such as `wordpress.com` or
  `github.io`) could make the ad blocker fail on rules written for "every country domain of a site".

**Lighter**

- After an update, Sofa compiles its two built-in lists again only when they have changed, instead of on the first
  start after every update. (They have changed in this version, so this first update still does it once.)
- The scripts Sofa adds to every page and frame (video controls, in-page ad blocking, downloads) are sent without
  their comments and indentation: about 28 % less text for the TV to read in each frame.
- Sofa Player is set up only the first time it plays: leaving or closing Sofa no longer builds it for nothing.
- Less work while you browse and watch: the video bar no longer redraws itself twice a second while hidden, the
  Downloads screen redraws only the downloads that changed, the Home screen's Downloads button no longer changes
  four times a second during a download, and pictures and scripts no longer go through the video finder's and
  the allowed sites' checks on every page.

**Smaller things**

- The bundled lists are refreshed: about 91,000 StevenBlack and 71,000 HaGeZi pop-up domains.

## 1.3.2 (2026-12-07)

**Scrolling**

- **Channel+/− and Page Up/Down scroll wherever the pointer is**, and so does a game pad's L2/R2. Before, they did
  nothing with the pointer near the top or bottom of the screen, and a quarter of each press was lost in the middle.
  The right stick and scroll mode no longer stop near the edges either. A press now scrolls the same distance
  everywhere, a little more than before. A scrolling panel that sits at the very top or bottom edge of the screen
  may now scroll the page instead of itself.

**Video**

- **Hold OK for 2×.** While a video plays in full screen with the controls hidden, hold OK (or a game pad's A) to
  watch at double speed; let go and it plays at the speed from before, 1.5× included. A "Playing at 2x" sign shows
  at the top right. A short press of OK now brings up the controls when you let go, not when you press. It does
  nothing on a paused video, with the controls already up, or on a live stream, and it does not work with TalkBack
  on, where TalkBack takes the OK key itself. Some TV remotes over HDMI-CEC send OK only once, however long it is
  held: there, holding OK for half a second plays at 2× until the next key. That key brings back the speed from
  before and then does what it always does, except OK, which only ends the 2×.
- **A word when a video won't load.** When a video in full screen stays stuck loading for 15 seconds, a line says
  so ("The video is still loading. The site may be slow or out of reach."), and TalkBack reads it, instead of a
  silent black screen. It goes as soon as the video moves.

**Smaller things**

- The bundled lists are refreshed: about 81,000 StevenBlack and 72,000 HaGeZi pop-up domains.
- **Stronger ad blocking no longer makes a video site show its "ad blocker detected" wall.** One of EasyList's
  hiding rules hid the empty box the site checks for; Sofa now leaves that box visible there, and only there. No
  request is let through that was blocked before.

## 1.3.1 (2026-11-23)

**Bookmark folders**

- **Keep bookmarks in folders**, folders in folders. The Bookmarks screen shows one folder at a time: an "Up to…"
  row, its folders A to Z, then its bookmarks, with the path in the heading ("Bookmarks › News › Tech"). New
  folder, Move, Rename and Delete work with the remote's arrows, OK and Back alone: a row's buttons show their name
  when focused, a long press of OK (or the Menu key) lists the same actions, and Move picks the folder from a list,
  no typing. Back goes back through the folders you came through before it leaves the screen. Deleting a folder
  deletes what is in it, after a question that says how many bookmarks go, with Cancel focused.
- **The start page shows your folders** in the Bookmarks row before your bookmarks; a folder opens on the
  Bookmarks screen, and Back returns to its card. When more is at the top than the row holds, its last card is
  "All bookmarks".
- **Import keeps the browser's folders.** What was on its bookmarks bar comes in at the top; its other folders
  (Other bookmarks, Mobile bookmarks, Reading List…) come in as folders. A folder of the same name in the same place
  is used again, so importing a file twice adds nothing, and the report says how many folders the new bookmarks went
  into. Export writes the folders, so a desktop browser gets the same tree.
- **Settings backup keeps the folders**, empty ones too. Sofa 1.3.0 reads a backup made with this version, but
  puts every bookmark at the top; a 1.3.0 backup puts them at the top here.
- Each address is bookmarked once, in one folder; the star in the page menu still adds to the top. Bookmarks
  already there when you update stay at the top.

**Custom DNS**

- **DNS over TLS and plain DNS** can be typed in as a custom address, next to DNS over HTTPS: `tls://dns.example`
  (port 853 unless one is given) or an IP address such as `192.0.2.53` (port 53 unless given), a DNS on your own
  network for example. Settings says for each whether its lookups are encrypted: DNS over TLS is, plain DNS isn't, so
  the network can see and change them. The listed services stay DNS over HTTPS.
- **Plain `http://` pages with a custom DNS:** each request now gets its own connection, as intended. A site that
  kept its connections open used to receive the page's next requests through the same one, in the form meant for
  Sofa's DNS relay rather than for the site.
- Plain DNS asks each time with a random query id from a new random port and takes only an answer to that exact
  question, as DNS resolvers do against forged answers; an answer too long for UDP is asked again over TCP. A DNS
  over TLS server must show a certificate for its name, or for its IP address when given by address.
- When the TV's network changes, connections to the chosen DNS that were kept open are closed too.
- In Sofa 1.3.0, a settings backup with a DNS over TLS or plain DNS address leaves that DNS out and says how many
  settings it left out.
- **A new listed service: Digitale Gesellschaft** (Switzerland), unfiltered, in the Private group after
  UncensoredDNS. A non-profit for digital rights runs it, and it stores no lookups.

**Browse as**

- **Browse as for one site.** Choosing a mode under "Browse as" in the page menu now asks "This site" or "All
  sites", with This site first. A site's own choice covers its whole page, frames from other sites in it included,
  and what Sofa fetches for it: Sofa Player, "Play in…" and downloads. Every other site follows the Browse as setting,
  which "All sites" changes. The menu button says "(this site)" when the page has a choice of its own; Settings →
  Sites with their own Browse as lists them, and choosing one there makes it follow the setting again.
- A site is the name it is registered under, so `www.example.co.uk` and `example.co.uk` share one choice. Each tab
  presents its own page's choice.
- When a page leads to a site with another choice, by a link, a script or a redirect, Sofa stops that load and
  starts it again as the new site wants, without telling the site which page it came from. A form sent to such a
  site, and a page that goes back by itself, load as the page before; the next page is right again.
- In private browsing, a choice for one site lasts until private browsing ends and is never stored.
- Settings backup keeps the sites' choices. Sofa 1.3.0 reads such a backup and leaves them out.
- A menu button at the edge of its row moves its label inwards, so a long one shows whole.

**TalkBack**

- **Questions are read out.** A question with no title (deleting a folder and what is in it, Delete all, clearing
  browsing data, deleting a download, resetting the menu or start page, turning a confirmed switch off) is now said
  when it opens; TalkBack on a TV said only the app's name and Cancel.
- **Deleting or moving says what happened.** On the Bookmarks and History screens, "Bookmark removed", "Removed
  from History", "Folder deleted" and "Moved to …" show for a few seconds in a line at the bottom, which TalkBack
  reads after the row that took the place; they were toasts, which TalkBack on a TV doesn't read.
- Sofa has a second way to tell that a screen reader is on, for when Android's list of running services comes back
  empty.

**Smaller things**

- The old-WebView warning now starts below version 146.
- The bundled lists are refreshed: about 76,000 StevenBlack and 73,000 HaGeZi pop-up domains.

## 1.3.0 (2026-11-08)

**Site filters**

- **Block whole sites by category** (Settings → Site filters, each off until turned on): adult sites, gambling (in
  three sizes, "More sites" recommended), unsafe sites (fake downloads and malware) and drugs, or any list of
  domains by its address. A blocked site is stopped however you reach it, a typed address, a bookmark, a link or a
  redirect, and so is anything a page loads from it, with ad blocking on or off. So is what Sofa fetches itself,
  which never contacts a blocked site, not even when an allowed one redirects there: a video from a blocked site
  doesn't play in Sofa Player, isn't handed to another app with "Play in…" (redirects and a stream's playlists
  followed), and isn't downloaded, nor is a start page picture or a file imported from a web address; a notice says
  why. The block screen names the list
  and offers Go back or Allow this site; Allowed sites in Settings takes a site back. Go back returns to the last
  page that isn't blocked, and a blocked link from another app, or opened in a new tab, shows the block screen over
  the page you're on without making a tab for it; a blocked site is never kept as a tab or as where you left off. A
  link that comes while a block screen shows opens in front of it, and a tab still on a blocked site shows its block
  screen again when you come back to it. In private browsing an allow lasts only until private browsing ends and is
  never stored.
- Reading a large list takes far less memory than before, which also helps the ad lists.

**Custom DNS**

- **DNS over HTTPS** (Settings → DNS, off until you choose): a main and a fallback DNS from services ranked in four
  groups, from most to least private (Private, Private with trade-offs, Limited privacy, Utility-first), each with
  what it blocks; filtered and unfiltered versions where a service has both; or any other service by its address.
  It covers pages, Sofa Player, downloads and list updates. When neither service can be reached, the TV's own DNS
  takes over so pages keep loading, and a notice says so; with **Never use your TV's DNS** on, sites stop loading
  instead. A site a service refuses or can't look up stays unresolved and never goes to the TV's DNS. Home-network
  names always use the TV's DNS. Test shows how fast each one answers.

**Parental PIN**

- **A PIN for Settings and the blockers** (Settings → Parental PIN, off until you set one): once set, Sofa asks for
  it before Settings open, ad blocking is turned off, a site is let through Site filters, private browsing starts,
  History is deleted, bookmarks are imported or a picture from a page becomes the start page background. It is
  entered with the remote's arrows or number keys, kept only as a salted hash, and wrong tries lead to a growing
  pause.

**Menu buttons**

- **Your own menu** (Settings → Menu buttons): put the menu's buttons in the order you like and hide the ones you
  don't use. Pick a button up with OK, move it with the arrows and put it down with OK; the menu as it will look is
  shown below the list. Home and Settings always stay in the menu. Clearing browsing data keeps your menu, and Reset
  brings back the default one.

**Bookmarks**

- **Import and export bookmarks** (Bookmarks → Import or export) as the bookmarks file every desktop browser
  reads and writes. Export saves it in Download; import takes it from the TV's file picker where there is one, from
  a web address, or from a file Sofa saved. Bookmarks you have stay as they are, and copies are skipped. With a
  parental PIN, an import asks for it.
- **Long lists stay quick:** Bookmarks and History make only the rows on screen, so thousands of imported
  bookmarks open at once and take little memory, and Delete all clears them in one go. The start page reads only the
  bookmarks it shows.

**Settings backup**

- **Export and import settings** (Settings → Backup): one file with your settings, filter lists, allowed sites,
  Quick access and bookmarks, to set up another TV or to come back after a reset. It is protected with a password
  you choose, with the encryption built into Android (PBKDF2-HMAC-SHA512 and AES-256-GCM), unless you choose "No
  password". Import takes the file from the TV's file picker, a web address or a file Sofa saved: your settings
  become the file's, and its lists, sites, Quick access and bookmarks are added to yours. Your PIN, history,
  cookies, open tabs and start page picture are never in the file.

**Start page**

- **Arrange the start page** (Settings → Start page): reorder and hide its rows and buttons, and show up to 48
  bookmarks, in one to four rows of 12. It is edited like the menu, with the start page as it will look shown
  below the list. Settings and the search bar always stay, and a hidden Private button comes back while private
  browsing is on. Clearing browsing data keeps your start page, and Reset brings back the default one.
- **A background of your own** (Settings → Start page background): choose a colour, gradient or your own picture
  (up to 4K) for the start page. Hold OK on a picture on any page and choose "Set as start page background", or,
  on TVs that have one, pick a picture with the file picker. Sofa keeps its own copy on the TV, only the part the
  start page shows and without the photo's details (EXIF), and Dim keeps the titles readable over it. The
  picture's memory is freed while a page is in front. Private browsing keeps its own look.
- **Open at start** (Settings → Open at start): Sofa can start on the start page (as before), on a web page you
  choose (typed once, or the page that is open), or where you left off, which also brings your page back when the
  TV closes Sofa in the background. A link sent from another app still opens first, and Home in the menu always
  opens the start page. Where you left off never keeps a private page, and clearing browsing data, or "Clear
  browsing data on exit", forgets it.
- **A page you leave stays quiet**: behind the start page, and while Sofa is in the background, a page no longer
  plays sound through Web Audio, its videos pause in every frame, and its scripts stop. If it tries to go to another
  site meanwhile, it stays where it was; when you come back, a notice names the site and Allow once in the menu
  opens it. Back to the page resumes its sound; videos stay paused where they were, also after the remote's Home key.

**Tabs**

- **Tabs in the menu**: a strip next to the address, at the top of the menu. New tab opens the start page in a tab
  of its own; OK on a tab brings it up; OK on the tab you are on, or holding OK on any tab, closes it, the others
  or all of them. Hold OK on a link for "Open in new tab". Up to 10 tabs.
- **Light on memory**: only the tab you look at runs. The others rest like a page behind the start page: no sound,
  videos paused, nothing opened on their own. Past what the TV has room for, after 10 minutes out of sight, or when
  Android runs short of memory, a tab's page is unloaded (so its scripts stop too), and loads again with its back
  and forward history when you come back to it.
- Tabs with the same title, such as two pages of one site, show their addresses in the strip, shortened in the
  middle so the part where they differ shows.
- **Private tabs kept apart**: private browsing has its own tabs, and your normal tabs wait until it ends.
- **Tabs come back after a restart**, as addresses only: never private tabs, and none with "Clear browsing data on
  exit". Each page loads when you choose its tab. Open at start still decides what shows first: the start page,
  your web page (in a tab of its own, the same one each time), or the tab you were on.
- A link sent from another app opens in a new tab, so the page you had stays. Back on the start page of a new tab
  you didn't use closes it again.
- A window a page opens still replaces the page in its tab, so the pop-up blocker and "Allow once" work as before.
- Fixed: private browsing's cookies, site storage and cache are erased as soon as it ends, not at the next start,
  and a second private session in the same run no longer finds the first one's cookies.

**TalkBack**

- **Sofa's own screens work with a screen reader**: every button, tile and row says what it is, switches say on or
  off, the tab in sight and the chosen colour say they are selected, the parental PIN's digits and a video's position
  say their value as it changes, the Menu buttons and Start page editors say where an item is as you move it, and
  notices over a video are read out. With TalkBack on, pages open without the pointer, so the arrows move between
  links and fields and TalkBack reads them; Pointer in the menu still brings it back.

**Support Sofa**

- **Donation addresses** (Settings → About → Support Sofa, and the README): Bitcoin (silent payment), Lightning,
  Monero, Zcash (shielded) and Ethereum. Each shows its QR code, large enough to scan with a phone's wallet app from
  the sofa, with the full address and a Copy button. Nothing is sent anywhere. The Google Play build doesn't have it.

**Smaller things**

- Fixed: a pop-under that rides on a press on a picture link (a series card, a thumbnail) is blocked, and the link
  opens. Sofa now reads where a picture link goes; before, a press on one let any window through.
- "Continue from" goes as soon as the video reaches that place, whether it played there or you skipped ahead.
- Video info ends with the TV's own decoders: for AV1, HEVC, VP9 and H.264, the largest picture its hardware and
  software decoders take, as the TV reports it. A codec the TV has no decoder for but WebView decodes itself says so.
- When the TV's decoder can't play a picture, the notice adds that another app may play it with "Play in…".
- Back on the start page from a page, the card you opened it with has focus again, not the first one.
- A page that didn't load keeps its address as its name on its tab, in a new bookmark and in History, not the
  error page's title.
- Update all lists shows "Updating…" on the lists until they are done.
- Dialog buttons, "Updated …" times and dates are in English like the rest of Sofa, on a TV set to another
  language too.
- A filter list or bookmarks file that couldn't be downloaded says why in plain words ("example.com wasn't found.
  Check the address.") instead of the network's technical message.
- Private browsing no longer leaves an empty settings file behind for each session.
- A TV without a working Android System WebView now gets a screen that says so and what to look for, instead of
  Sofa closing at once.
- Turning ad blocking off for one site in private browsing lasts only until private browsing ends and is never
  stored, like a site let through Site filters there.
- Notices over the video stay up longer when they say more (5 seconds, and a second more for every ten words), and
  the notice that a page tried to open a site while you were away stays up longer too.
- The old-WebView warning now starts below version 144.
- The bundled lists are refreshed: about 78,000 StevenBlack and 80,000 HaGeZi pop-up domains.

## 1.2.2 (2026-10-30)

**Sofa Player**

- **4K and 60 fps on more TVs:** Auto now plays the stream's best picture, such as 4K or 1440p at 60 fps, when the
  TV's hardware decoder says it plays it. Before, many TVs got a smaller picture, often at 30 fps, because of the
  frame rates their maker listed. If such a picture drops frames, Auto moves to a smaller one and says so.
- **Steps down instead of giving up:** when the TV can't decode one of the stream's pictures, Sofa Player goes on
  from the same point with another one (smaller, or another codec), and says which over the video and in Video info.
- **One decoder per video:** the page's own video now rests while Sofa Player plays, which frees its hardware
  decoder and some memory, and helps a second 4K video in a row find one. When Sofa Player only gets a software
  decoder, it keeps to 1080p at 30 fps, or hands the video back to the site's player.
- **Open videos in Sofa Player straight from the page:** a video you start on the page yourself, with sound and a
  minute or longer, goes fullscreen in Sofa Player at once, without Back and Watch. Muted previews and short ads
  stay on the page. On by default; Settings → "Open videos in Sofa Player" turns it off.
- Fixed: on Back from Sofa Player, a muted preview elsewhere on the page could get the position instead of the video
  you watched.

**Watch**

- **Watch by itself** (Settings, off by default): runs Watch on its own once a page has loaded, on every site or only
  on the sites you choose in the menu. It runs once per page and stops as soon as you press a key.
- Watch now reaches a video under an invisible ad layer, and when a layer you can see covers the video, it says so
  instead of "No video found".

**Play in another app**

- Players that can't open Sofa's copy of a stream, such as C Media Player, get the site's address instead.

**Ad blocking**

- Sofa offers Stronger ad blocking (EasyList and EasyPrivacy) once at start, with what it costs. Settings changes it
  any time.
- The bundled lists are refreshed: about 77,000 StevenBlack and 51,000 HaGeZi pop-up domains.

**Other**

- A link sent from another app or a phone remote while Sofa's menu is open now closes the menu and loads.
- The old-WebView warning now starts below version 143.
- `SECURITY.md` says how to report a security problem privately.

## 1.2.1 (2026-10-27)

**Sofa Player**

- **Your choices stay:** the quality, sound and subtitles you pick on the bar now stay for the next videos, on every
  site: the same quality or the nearest lower one, and the same language for sound and subtitles. Private browsing
  uses them but saves nothing new. Settings → Sofa Player → "Forget my player choices" goes back to Auto and the
  TV's own settings.
- **Starts sharp:** with HLS streams, Sofa Player starts at the quality the site's player was showing, instead of a
  lower one for the first seconds.
- **Says why:** when Watch leaves a video with the site's player (protected, no stream Sofa Player can open, or one
  it can't read or play), a short note in fullscreen says why, and Video info keeps the reason.
- Fixed: after a video Sofa Player couldn't take over, later videos in the same session could stay with the site's
  player, because Sofa looked for their stream only once.

## 1.2.0 (2026-10-26)

**Sofa Player**

- **Sofa's own video player:** in fullscreen, Sofa now plays the site's stream in its own player when it can: 4K at
  full resolution on 4K TVs, HDR when the stream and the TV have it, and a choice of quality, sound and subtitles on
  the bar. It takes over at the same moment, without a jump, and "Site's player" on the bar goes back. Protected
  videos and videos under a minute stay with the site's player. Settings → Sofa Player turns it off.
- At the end of a video, the site's player plays the last moment, so the site moves on as usual (its next episode
  or end screen).
- **HDR stays HDR:** when a stream offers HDR and SDR versions, Auto keeps to the HDR ones on HDR TVs (and to SDR on
  others), so a film doesn't change look halfway.
- **Quality:** pick one by hand and it stays for that site until Sofa closes.
- **Subtitles** follow the TV's caption setting. When the stream has none of its own, the page's subtitle files are
  used, and the ones the site was showing stay on.
- If Sofa Player only gets a software decoder while the TV has a hardware one, it pauses the site's video and tries
  once more.
- Match frame rate uses the stream's own frame rate, and Video info shows the stream's format, the decoder and the
  frames shown and dropped.

**Play in another app**

- **Works on many more sites:** Sofa now hands over the whole stream the site's player uses, not just one part of
  it, with the page's subtitle files and the position, and with what the site expects from a player. Sites that
  only let the browser read their stream get a private copy that VLC and Just Player can open.
- **Settings → Play in…** chooses the app, or "Ask every time" to pick on each press.
- **Always play in another app (experimental, off by default)** sends fullscreen videos straight to that app.
- When a video can't be handed over (protected, only inside the page, or no player installed), fullscreen says why.

**Game pads**

- Xbox, PlayStation, 8BitDo and other pads work like in a console browser: the left stick moves the pointer, the
  right stick scrolls, A selects, B goes back, X watches the page's video, Y searches, and the bumpers and triggers
  go back, forward and page up and down. In fullscreen video they play, seek and switch subtitles. Settings → Game
  controller shows every button.

**Links and images**

- **Hold OK on a link or an image** for its menu: open it in another app, copy or share its address, or download
  it (links to files and pictures). Anywhere else, holding OK still switches to scroll mode.

**Better ad blocking**

- **Filter lists** in the formats of uBlock Origin, Adblock Plus and hosts files: Sofa now understands rules for
  parts of a site (such as `/ads/banner`), rule options, exceptions, and rules that hide the empty boxes ads leave
  behind, including ads a page adds after it has loaded.
- **Stronger ad blocking:** one switch in Settings adds EasyList and EasyPrivacy.
- **Settings → Filter lists:** add lists by address, switch each one on or off, see how many rules each brings,
  update them all at once, or go back to the copy that came with Sofa.
- **Automatic list updates,** every few days, if you want them: Sofa asks once.
- The two lists Sofa came with stay on. A blocklist address you set yourself is kept as a list of its own.
- Blocking still happens entirely on the TV, and lists are downloaded without cookies.
- **Faster start:** lists are stored ready to use, so they load in a moment instead of being read again each time.

**Far fewer pop-ups**

- A press anywhere on a page no longer opens an ad in place of the page: windows that a script opens to another
  site are blocked unless you pressed a link to it, and so are the invisible links that pop-under networks lay over
  a page. Your press then usually reaches what you were pressing.
- A press on a link can't also open an ad, and a page can't send itself to an ad site as it opens a window.
- The pop-up rules of filter lists now count too.
- Ads with a broken security certificate no longer interrupt the page with a warning; only the page itself can.
- Buttons that open another site's window on purpose (some "Sign in with…" or payment buttons) are blocked like
  pop-ups too: "Allow once" in the menu opens them.

**Smaller things**

- **0.75x** playback speed.
- "Continue from" no longer turns up on another video or page.
- **Fixed:** after changing a setting, the focus went back to the top of Settings; it now stays on that setting.

## 1.1.0 (2026-10-20)

**Watching video**

- **Watch:** press Play on the remote, or Watch in the menu, and Sofa finds the video on the page and plays it
  fullscreen, even when it comes from another site.
- **New buttons in fullscreen:**
  - subtitles on and off, when the video has them;
  - picture-in-picture, on TVs that support it;
  - Video info: the video's quality and frame rate, and whether the TV decodes it in hardware;
  - Play in another app: open the video in VLC, MX Player or another player. Android asks the first time and Sofa
    remembers; hold OK on the button to pick another one.
- **Continue where you stopped** in long films.
- **Sharper video on 4K TVs:** in fullscreen, sites can now send their 4K stream.
- **Smoother films (experimental):** turn on "Match frame rate" in Settings, and the TV switches to the film's
  frame rate, such as 24 per second, while it plays fullscreen. Only on TVs that support it; the screen goes dark
  for a moment when it switches.
- **The screen stays on** while a video plays, and can go to sleep again when you pause.

**Fewer ads and pop-ups**

- Pop-ups and pages that jump to ad sites on their own are blocked, now with a second list made for pop-up ads.
  Links you press still work, and "Allow once" in the menu opens something that was blocked.
- Fewer "please turn off your ad blocker" messages.
- The Ad block button in the menu shows how many things were blocked on the page.

**Browsing and settings**

- **Find in page,** typed or spoken.
- **Keep history for** 7, 30 or 90 days, always or never. Your choice from 1.0.0 carries over.
- **Protected video** (the kind streaming services lock): ask for each site, always allow, or always block.
- Sofa tells you when your TV's web engine is very old and needs an update, and About shows its version.
- **Fixed:** ad blocking and its count now work from the moment a page starts loading.

## 1.0.0 (2026-10-19)

First public release.

- **Remote-control browsing:** a D-pad mouse pointer that accelerates while held, with hover, drag, edge
  scrolling, a scroll mode, and a D-pad mode for sites built for keyboards.
- **Back-key menu:** address, navigation, bookmarks, history, per-site ad blocking, "Browse as" user agents and
  zoom.
- **Home screen:** your own quick-access tiles, most visited sites and recent bookmarks.
- **Video:** a fullscreen control bar with seeking, play/pause, scrubbing and playback speed.
- **Privacy:**
  - ads and trackers blocked on the device, and third-party cookies blocked;
  - no Do Not Track header, and a desktop user agent by default, so Sofa blends in;
  - private browsing in a separate WebView profile where the WebView supports it;
  - no analytics, accounts or servers of its own.
- **Search:** you choose the engine at first start, from twelve. Suggestions come from your bookmarks and history,
  and voice search runs in Sofa's own screen.
- **Downloads:** pause and resume, automatic retries, and downloads that keep going in the background.
- **Themes:** Dark and Light, or the same as the TV.
- **Updates:** opt-in update checks for copies installed from GitHub.
