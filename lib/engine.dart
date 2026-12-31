import 'dart:convert';
import 'dart:ui';

import 'package:flutter/services.dart';

class PoseUiState {
  const PoseUiState({
    required this.state,
    this.overlayPoints = const [],
    this.hintText,
    this.scorePercent,
    this.frameAspect = 0.75,
    this.checks = const [],
    this.roll,
    this.pitch,
  });

  final String state; // searching | aligning | holding | capturing
  final List<Offset> overlayPoints; // normalized, unmirrored
  final String? hintText;
  final int? scorePercent;
  final double frameAspect;
  final List<bool?> checks; // আলো, ফোন সোজা, ফ্রেমিং, ব্যাকগ্রাউন্ড; null = এখনো মাপা হয়নি

  final double? roll; // ফোন কত ডিগ্রি কাত
  final double? pitch; // ক্যামেরা কত ডিগ্রি নিচে তাক করা; ওপরে হলে ঋণাত্মক

  factory PoseUiState.fromJson(Map<String, dynamic> json) => PoseUiState(
        state: json['state'] as String,
        overlayPoints: [
          for (final p in json['overlayPoints'] as List)
            Offset(((p as List)[0] as num).toDouble(), (p[1] as num).toDouble()),
        ],
        hintText: json['hintText'] as String?,
        scorePercent: json['scorePercent'] as int?,
        frameAspect: (json['frameAspect'] as num?)?.toDouble() ?? 0.75,
        checks: (json['checks'] as List?)?.cast<bool?>() ?? const [],
        roll: (json['roll'] as num?)?.toDouble(),
        pitch: (json['pitch'] as num?)?.toDouble(),
      );
}

class Engine {
  static const _method = MethodChannel('posesathi/engine');
  static const _events = EventChannel('posesathi/engine/stream');
  static const _permissions = MethodChannel('posesathi/permissions');

  Stream<PoseUiState> get states => _events
      .receiveBroadcastStream()
      .map((e) => PoseUiState.fromJson(jsonDecode(e as String) as Map<String, dynamic>));

  Future<bool> requestPermission() async => await _permissions.invokeMethod<bool>('request') ?? false;
  Future<void> start(Map<String, Object> args) => _method.invokeMethod('start', args);
  Future<String> extractPose(String path) async => (await _method.invokeMethod<String>('extractPose', {'path': path}))!;
  /// ছবির মানুষটার বাইরের রেখা [out]-এ PNG করে লেখে; মানুষ না পেলে false।
  Future<bool> outline(String path, String out) async =>
      await _method.invokeMethod<bool>('outline', {'path': path, 'out': out}) ?? false;
  /// অ্যাপে রাখা ছবিটার গ্যালারি-কপি মোছে; কয়টা মুছল সেটা ফেরত দেয়।
  Future<int> deleteFromGallery(String path) async =>
      await _method.invokeMethod<int>('deleteFromGallery', {'path': path}) ?? 0;
  /// ক্যামেরা যতটা পারে ততটা জুম করে, আসল অনুপাতটা ফেরত দেয়।
  Future<double> setZoom(double ratio) async =>
      await _method.invokeMethod<double>('camera.zoom', {'ratio': ratio}) ?? 1;
  /// ফ্ল্যাশ চালু হলে true; ক্যামেরায় ফ্ল্যাশ না থাকলে false।
  Future<bool> setFlash(bool on) async =>
      await _method.invokeMethod<bool>('camera.flash', {'on': on}) ?? false;
  /// Enables continuous torch illumination (not the still-photo flash).
  Future<bool> setTorch(bool on) async =>
      await _method.invokeMethod<bool>('camera.torch', {'on': on}) ?? false;
  /// Exposure compensation uses the camera's supported integer EV steps.
  Future<void> setExposure(int value) =>
      _method.invokeMethod('camera.setExposure', {'value': value});
  /// Focus at normalized preview coordinates (0..1).
  Future<void> focusAt(double x, double y) =>
      _method.invokeMethod('camera.focus', {'x': x, 'y': y});
  /// প্রতিটা ছবির {score, good, bad}, যে ক্রমে পাঠানো সেই ক্রমে।
  Future<String> suggest(List<String> paths) async =>
      (await _method.invokeMethod<String>('suggest', {'paths': paths}))!;
  Future<void> stop() => _method.invokeMethod('stop');
  Future<List<String>> capture() async => List<String>.from(await _method.invokeMethod('capture') as List);
  Future<void> restart() => _method.invokeMethod('restart');
  Future<void> save(String path) => _method.invokeMethod('save', {'path': path});
  Future<void> switchLens(String lens) => _method.invokeMethod('camera.switch', {'lens': lens});
}
