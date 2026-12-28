import { after, before, beforeEach, describe, it } from 'node:test';
import { readFileSync } from 'node:fs';
import { assertFails, assertSucceeds, initializeTestEnvironment } from '@firebase/rules-unit-testing';
import { collection, deleteDoc, doc, getDoc, getDocs, limit, query, setDoc, updateDoc, where } from 'firebase/firestore';

const env = (projectId, file) =>
  initializeTestEnvironment({ projectId, firestore: { rules: readFileSync(file, 'utf8') } });

const pose = (over = {}) => ({
  id: 'p1', ownerId: 'alice', visibility: 'private', status: 'pending', tags: ['eid'], people: 1,
  landmarks: Array.from({ length: 33 }, () => ({ x: 0.5, y: 0.5, z: 0, visibility: 1 })), version: 1, ...over,
});

describe('V1 rules', () => {
  let t;
  before(async () => { t = await env('demo-posesathi-v1', 'firestore.rules'); });
  after(() => t.cleanup());
  it('closes everything, even to a signed-in admin', async () => {
    const db = t.authenticatedContext('alice', { admin: true }).firestore();
    await assertFails(setDoc(doc(db, 'poses/p1'), pose()));
    await assertFails(getDoc(doc(db, 'poses/p1')));
  });
});

describe('community rules', () => {
  let t, alice, bob, anon, admin;
  before(async () => {
    t = await env('demo-posesathi', 'firestore.community.rules');
    alice = t.authenticatedContext('alice').firestore();
    bob = t.authenticatedContext('bob').firestore();
    anon = t.unauthenticatedContext().firestore();
    admin = t.authenticatedContext('mod', { admin: true }).firestore();
  });
  beforeEach(() => t.clearFirestore());
  after(() => t.cleanup());

  const seed = (over) => t.withSecurityRulesDisabled((c) => setDoc(doc(c.firestore(), 'poses/p1'), pose(over)));
  const live = { visibility: 'public', status: 'approved' };
  const ref = (db) => doc(db, 'poses/p1');

  it('owner can create, read, edit and delete', async () => {
    await assertSucceeds(setDoc(ref(alice), pose()));
    await assertSucceeds(getDoc(ref(alice)));
    await assertSucceeds(updateDoc(ref(alice), { tags: ['wedding'], version: 2 }));
    await assertSucceeds(deleteDoc(ref(alice)));
  });

  it('nobody else can create, edit or delete it', async () => {
    await assertFails(setDoc(ref(bob), pose()));
    await assertFails(setDoc(ref(anon), pose()));
    await seed(live);
    await assertFails(updateDoc(ref(bob), { tags: [], version: 2, status: 'pending' }));
    await assertFails(updateDoc(ref(bob), { ownerId: 'bob', version: 2, status: 'pending' }));
    await assertFails(deleteDoc(ref(bob)));
    await assertFails(deleteDoc(ref(anon)));
  });

  it('pending, rejected and private poses are hidden', async () => {
    for (const over of [{ visibility: 'public' }, { visibility: 'public', status: 'rejected' }, { status: 'approved' }]) {
      await seed(over);
      await assertFails(getDoc(ref(bob)));
      await assertFails(getDoc(ref(anon)));
    }
  });

  it('public queries need both filters and a limit', async () => {
    await seed(live);
    const col = collection(anon, 'poses');
    const both = [where('visibility', '==', 'public'), where('status', '==', 'approved')];
    await assertSucceeds(getDocs(query(col, ...both, limit(20))));
    await assertFails(getDocs(query(col, ...both)));
    await assertFails(getDocs(query(col, ...both, limit(51))));
    await assertFails(getDocs(query(col, both[0], limit(20))));
  });

  it('rejects invalid documents', async () => {
    const bad = [
      { status: 'approved' }, { visibility: 'friends' }, { version: 2 }, { people: 0 }, { people: 2 },
      { landmarks: [] }, { tags: ['x'.repeat(31)] }, { tags: [5] }, { tags: Array(11).fill('a') },
      { id: 'other' }, { photo: 'data' },
    ];
    for (const over of bad) await assertFails(setDoc(ref(alice), pose(over)));
  });

  it('owner edits cannot self-approve, skip versions or change owner', async () => {
    await seed(live);
    await assertFails(updateDoc(ref(alice), { tags: [], version: 2 }));
    await assertFails(updateDoc(ref(alice), { status: 'pending', version: 3 }));
    await assertFails(updateDoc(ref(alice), { status: 'pending', version: 2, ownerId: 'bob' }));
  });

  it('admin may change status only', async () => {
    await seed({ visibility: 'public' });
    await assertFails(updateDoc(ref(admin), { status: 'approved', tags: ['x'] }));
    await assertSucceeds(updateDoc(ref(admin), { status: 'approved' }));
    await assertSucceeds(getDoc(ref(anon)));
  });

  it('reports: own name, published pose, once, admin-only reading', async () => {
    const report = (over = {}) => ({ poseId: 'p1', reason: 'spam', reporterId: 'bob', ...over });
    const r = (db) => doc(db, 'reports/p1_bob');
    await seed({ visibility: 'public' });
    await assertFails(setDoc(r(bob), report()));
    await seed(live);
    await assertFails(setDoc(r(anon), report()));
    await assertFails(setDoc(r(bob), report({ reporterId: 'alice' })));
    await assertFails(setDoc(r(bob), report({ reason: 'x'.repeat(501) })));
    await assertFails(setDoc(doc(bob, 'reports/random'), report()));
    await assertSucceeds(setDoc(r(bob), report()));
    await assertFails(setDoc(r(bob), report({ reason: 'again' })));
    await assertFails(getDoc(r(bob)));
    await assertSucceeds(getDoc(r(admin)));
  });
});
