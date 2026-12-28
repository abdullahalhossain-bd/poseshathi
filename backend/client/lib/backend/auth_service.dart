import 'package:firebase_auth/firebase_auth.dart';

/// V1 needs no sign-in. Call ensureSignedIn() only when a feature needs a user id.
class AuthService {
  final FirebaseAuth _auth = FirebaseAuth.instance;

  String? get uid => _auth.currentUser?.uid;

  Future<String> ensureSignedIn() async =>
      _auth.currentUser?.uid ?? (await _auth.signInAnonymously()).user!.uid;

  /// Once cloud poses exist, delete them before calling this.
  /// Can throw FirebaseAuthException 'requires-recent-login'; show the web deletion link then.
  Future<void> deleteAccount() async => _auth.currentUser?.delete();
}
