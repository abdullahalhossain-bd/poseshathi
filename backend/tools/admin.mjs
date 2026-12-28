// Run on a trusted machine only. Needs: npm i firebase-admin, and GOOGLE_APPLICATION_CREDENTIALS.
// Never commit the service-account key.
//   node tools/admin.mjs grant <uid>   make a moderator
//   node tools/admin.mjs purge <uid>   delete a user's poses, reports and account
import { initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { getFirestore } from 'firebase-admin/firestore';

const [cmd, uid] = process.argv.slice(2);
if (!['grant', 'purge'].includes(cmd) || !uid) throw new Error('usage: admin.mjs grant|purge <uid>');
initializeApp();

if (cmd === 'grant') {
  await getAuth().setCustomUserClaims(uid, { admin: true });
} else {
  const db = getFirestore();
  for (const [name, field] of [['poses', 'ownerId'], ['reports', 'reporterId']]) {
    const snap = await db.collection(name).where(field, '==', uid).get();
    const writer = db.bulkWriter();
    snap.forEach((d) => writer.delete(d.ref));
    await writer.close();
  }
  await getAuth().deleteUser(uid);
}
console.log('done');
