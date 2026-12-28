# PoseSathi backend (Role 05)

## Status: PARTIALLY COMPLETE
- **Run hoyni:** security rules test (Firestore emulator-er download host blocked chilo). Tai acceptance criteria ekhono verified na.
- **Compile hoyni:** Dart code. `tools/admin.mjs`-o chalano hoyni.
- **Apnar account lagbe:** Firebase project create, deploy, Crashlytics ar Play Console.

## Skill
Official `github.com/firebase/agent-skills` (Apache-2.0), commit `0cda37b` (2026-12-24):
`firestore-rules-creation` ar `firebase-security-rules-auditor`. Rules eder checklist dhore likha.
Egulo prototype rules; launch-er age review lagbe.

## Test chalano
`npm install && npm test` (Node 22, Java 25). Othoba folder ta GitHub repo-r root-e push korun; Actions nije chalabe.

## Firebase setup
1. Console-e project khulun, Firestore (production mode) ar Anonymous sign-in chalu korun. Region pore bodlano jay na.
2. `npm i`, `npx firebase login`, `npx firebase deploy --only firestore --project <id>` (V1-er bondho rules jabe).
3. Flutter app-e: `flutter pub add firebase_core firebase_auth firebase_crashlytics firebase_messaging`, `flutterfire configure`.
4. `client/lib/backend` app-er `lib/`-e copy korun.
5. AndroidManifest-er `<application>`-e, jate permission-er age data na jay:
```xml
<meta-data android:name="firebase_crashlytics_collection_enabled" android:value="false" />
<meta-data android:name="firebase_messaging_auto_init_enabled" android:value="false" />
```
Android 13+ e `POST_NOTIFICATIONS` permission-o lagbe.

## Role doc-er rules theke ja bodlano
- Update/delete rule chilo na; owner nijer pose edit ba delete korte parto na.
- Field validation chilo na; je kono extra data (chobi-o) pathano jeto.
- Report rule chilo na.
- Admin shudhu `status` bodlate pare (main doc-e admin sob parto).

## PM/lead-er decision lagbe
1. **V1 rules puro bondho.** Community rules alada file-e, V2-te swap hobe.
2. **Report-e `reporterId` jog hoyeche** (main doc section 15 eta chay; role contract-e nei).
3. **Public approved pose sign-in chara porha jay** (contract onujayi). Sign-in badhyotamulok korle abuse komano sohoj.
4. **Anonymous account** phone bodlale harabe, ar anonymous user-o V2-te pose submit korte parbe. V2-r age Google sign-in ar App Check thik korun.
5. Main doc bole internet lage shudhu ads-er jonno; Crashlytics ar push-o internet ar data bebohar kore. Privacy policy-te likhte hobe.

## Jana limitation
- Rules `landmarks`-er shongkhya check kore, protiti point-er bhitorer data na. Moderation-e dekhte hobe.
- Admin approve korar somoy owner edit korle na-dekha version approve hote pare. Moderation tool-e transaction diye `version` milate hobe.
- Rate limiting nei.
