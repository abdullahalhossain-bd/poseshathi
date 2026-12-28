import 'package:firebase_messaging/firebase_messaging.dart';

/// Topic-based push: no device token is stored in our database.
class PushService {
  static const topic = 'announcements';
  final FirebaseMessaging _fcm = FirebaseMessaging.instance;

  /// Call only when the user turns notifications on.
  Future<bool> enable() async {
    final settings = await _fcm.requestPermission();
    if (settings.authorizationStatus != AuthorizationStatus.authorized) return false;
    await _fcm.setAutoInitEnabled(true);
    await _fcm.subscribeToTopic(topic);
    return true;
  }

  Future<void> disable() async {
    await _fcm.unsubscribeFromTopic(topic);
    await _fcm.setAutoInitEnabled(false);
    await _fcm.deleteToken();
  }
}
