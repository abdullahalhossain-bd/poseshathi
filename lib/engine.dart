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
  });

  final String state; // searching | aligning | holding | capturing
  final List<Offset> overlayPoints; // normalized, unmirrored
  final String? hintText;
  final int? scorePercent;
  final double frameAspect;

  factory PoseUiState.fromJson(Map<String, dynamic> json) => PoseUiState(
        state: json['state'] as String,
        overlayPoints: [
          for (final p in json['overlayPoints'] as List)
            Offset(((p as List)[0] as num).toDouble(), (p[1] as num).toDouble()),
        ],
        hintText: json['hintText'] as String?,
        scorePercent: json['scorePercent'] as int?,
        frameAspect: (json['frameAspect'] as num?)?.toDouble() ?? 0.75,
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
  Future<void> stop() => _method.invokeMethod('stop');
  Future<List<String>> capture() async => List<String>.from(await _method.invokeMethod('capture') as List);
  Future<void> restart() => _method.invokeMethod('restart');
  Future<void> save(String path) => _method.invokeMethod('save', {'path': path});
  Future<void> switchLens(String lens) => _method.invokeMethod('camera.switch', {'lens': lens});
}
