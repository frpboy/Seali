# Seali Privacy Policy

**Last updated: 29 November 2026**

**Version note:** the cookie-copy and backup descriptions in this policy apply to Seali **2.0.1** and later (the arm64-v8a build is version code 200010402, the only build Seali ships). Earlier versions write the plain-text cookie copy at app startup and exclude only the app database (not the built-in browser's data) from cloud backups and device-to-device transfer.

This policy describes the Android application **Seali**, developed by Rahul ([@frpboy](https://github.com/frpboy)) and maintained in the [frpboy/Seali repository](https://github.com/frpboy/Seali).

## Summary

- Seali does not require an account and does not provide a developer-operated cloud account or sync service.
- The current Android implementation does not include advertising or usage-analytics SDKs.
- Seali does not automatically upload your download history or saved cookies to the developer.
- Crash reports: the Google Play build and the F-Droid build never send them. Release builds from the developer's GitHub releases that include this feature send one minimal, fixed error notice when the app hits an error (see "Automatic error notices in GitHub release builds" below).
- Media downloads and optional update checks require network connections to the relevant third-party services. Those services have their own privacy practices.

## Information handled on your device

Seali processes information needed to provide its features, including:

- Media URLs that you paste, share with Seali, or enter.
- Download titles, formats, status, timestamps, and local file paths used for download history.
- Your preferences, command templates, and selected download locations.
- Cookies that you choose to use through Seali's built-in WebView or cookie feature.
- Diagnostic information such as app version details and stack traces when an error occurs.

Download history and application preferences are stored locally in the app's data area. Downloaded media is saved to the directory you select. Seali's crash screen and download-failure notifications can display diagnostic information, which may include web addresses or account-related details, and offer a copy action; this information stays on your device unless you choose to share it. Seali does not transmit these on-device reports (the crash screen and download-failure text) to the developer.

## Network connections and third-party services

### Media downloads

When you start a download, Seali uses its downloader components (including yt-dlp and FFmpeg where applicable) to contact the media provider or other services required to retrieve the content. Those services may receive your IP address, requested URL, user-agent and other request metadata. Their own privacy policies govern how they handle that information.

Seali handles cookies in a few places. Cookies from the built-in browser are held in the system-managed WebView cookie store on your device. Cookie profiles you save are stored in Seali's private app database. So the download engine (yt-dlp) can use them, Seali also writes a plain-text copy of the entire WebView cookie jar to a cookies.txt file in the app's cache directory, the first time a download that uses cookies needs it after the app starts, when you open the Cookies settings page, and when you open download settings (even if you have not turned cookies on). Seali no longer writes this copy at app startup, but a version that did may already have left one in your app's cache. That file can contain cookies for every site you have signed into in the built-in browser, not only the site you are downloading from. The cache directory is private to the app, but Android can delete cache files at any time. Cookies can identify or authenticate you to the sites they belong to. Only use cookies for accounts you control, and do not share cookie data with other people.

### Update checks

Depending on the distribution channel and your settings, non-Google-Play builds may contact GitHub's API for Seali release information and the yt-dlp release service for extractor updates. GitHub and the relevant release service receive ordinary connection metadata such as your IP address and request headers. The Google Play build is configured not to download yt-dlp at runtime; app updates for that build are delivered through its distribution channel.

### Error notices

GitHub release builds that include the error-notice feature send the notice described under "Automatic error notices in GitHub release builds" to Sentry, a third-party service, over HTTPS.

### External links

The About screen may open external services such as GitHub or the Seali support channel. When you follow an external link, that service's privacy policy applies to your activity there.

## Data sharing

The developer does not receive your download history or saved cookies through an automatic Seali upload service. The only automatic report is the minimal error notice described under "Automatic error notices in GitHub release builds", sent by GitHub release builds that include the feature, and by a test build the developer deliberately makes. Information is sent to a media provider when you request a download, and to update services when an update check or download is performed. You may also choose to copy or share diagnostic text yourself; the destination you choose then handles that information.

Seali does not sell personal information.

## Automatic error notices in GitHub release builds

Release builds downloaded from the developer's GitHub releases that include this feature (not the Google Play build and not the F-Droid build) send a minimal error notice to the developer's Sentry project when the app itself hits an error. Sentry is a third-party error-reporting service.

The notice is built from fixed values, not from the error. It contains exactly: a generic message ("app error - details withheld by privacy boundary"), a generic error type, the severity level, the app version name and version code, an environment label ("production" for release builds), a random event identifier generated fresh for each notice, and a timestamp. The random identifier is not tied to you, your device or any account. The notice does not contain stack traces, web addresses, file names or paths, cookies, account details, device or operating-system details, download history, or screenshots, and no usage sessions are recorded. At most one notice is sent per minute, and a failed send is dropped without retry.

Sending the notice is a network request, so, as with any request, Sentry sees your IP address as part of the connection. The notice itself does not contain it.

Debug and developer test builds do not send these notices, except a build the developer deliberately makes to test error reporting. Such a build labels its notices with the "test" environment label instead of "production", and otherwise sends the same fixed content.

This reporting has no setting in the app. To avoid it, use the Google Play or F-Droid build, which never send it.

## Retention and deletion

Application settings, download history, and saved cookie profiles remain in the app's local storage until you delete them. In Settings, under Network, Cookies, you can clear all cookies from the WebView cookie store and delete saved cookie profiles; these are separate actions. The plain-text cookies.txt copy in the app cache is not deleted by them and can remain until it is overwritten or the app's cache is cleared. Clearing the app's storage or uninstalling Seali removes the app's local data. Downloaded files are stored in the location you selected and are not necessarily deleted when the app is uninstalled; remove those files separately if you no longer want them.

Seali excludes its app database, which holds download history, saved cookie profiles, and command templates, from Android cloud backups and device-to-device transfer. Seali's backup configuration also excludes the built-in browser's data (the WebView store, which includes site logins) from cloud backups and device-to-device transfer; this backup and transfer behaviour has not yet been tested on a device, and backups made by earlier versions may already contain that data. Other app data, such as settings, may be included in backups depending on Android and your device's backup settings.

## Children's privacy

Seali is a general-purpose media utility and is not specifically directed at children. It does not provide a child account or profile system.

## Security

Seali uses Android's application storage and platform security controls. No method of local storage or network communication can be guaranteed to be completely secure. Keep your device updated and avoid sharing authentication cookies or diagnostic reports that contain information you do not intend to disclose.

## Changes to this policy

This policy may be updated when Seali's behavior or distribution channels change. The revision date at the top indicates the latest published version.

## Contact

For privacy questions or requests, email frpboy12@gmail.com. Do not include passwords, cookies, access tokens, or other private information in your message.
