# Data inventory (technical input for the privacy policy and Data safety form)
Check every row against each SDK's current data disclosure page before submitting.

| Source | Data | Purpose | When |
|---|---|---|---|
| Camera, photos, landmarks | stays on the device | app features | V1 |
| Crashlytics | crash traces, device and OS info, installation ID | stability | only if allowed |
| Firebase Auth (anonymous) | user ID, IP address | identify a user | only when a feature signs in |
| Cloud Messaging | installation ID, push token | announcements | only if enabled |
| AdMob (owned by the ads developer) | advertising ID, approximate location from IP, interactions | ads | rewarded ads |
| Community (V2) | landmarks, tags, user ID, reports. No photos | sharing | not active |

## Account deletion
If users can create an account, Google Play needs an in-app path and a web link for deletion requests.
The web page must name the app or developer and make the request route prominent.
Draft text: "PoseSathi account deletion: email <SUPPORT EMAIL> with your user ID (shown in Settings).
We delete the account and its cloud data within <N> days. Photos on your phone are not affected."
Fill both placeholders before publishing.

## Week 10 Play Console checklist
- [ ] Privacy policy on a live URL, also linked in the app
- [ ] Data safety form, including the deletion link if accounts exist
- [ ] Target audience and content rating; UMP consent for ads
- [ ] Release SHA-1 and SHA-256 added to the Firebase project
- [ ] Crashlytics test crash seen in the console from a release build
- [ ] Closed test: 12 testers, 14 days
