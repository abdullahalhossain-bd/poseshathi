import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:posesathi/camera.dart';
import 'package:posesathi/core.dart';

class One extends Engine {
  One(this.s);
  final PoseUiState s;
  @override
  Stream<PoseUiState> get states => Stream.value(s);
  @override
  Future<bool> requestPermission() async => true;
  @override
  Future<void> start(Map<String, Object> args) async {}
  @override
  Future<void> stop() async {}
  @override
  Future<List<String>> capture() => Completer<List<String>>().future;
}

void main() {
  setUp(() async {
    SharedPreferences.setMockInitialValues({'silent': true});
    Store.p = await SharedPreferences.getInstance();
  });
  for (final s in samples) {
    testWidgets(s.state, (t) async {
      await t.pumpWidget(MaterialApp(theme: theme, home: CameraScreen(poses.first, engine: One(s), preview: const SizedBox())));
      await t.pump();
      await t.pump(const Duration(milliseconds: 300));
      expect(find.text(s.hintText!), findsOneWidget);
      await expectLater(find.byType(CameraScreen), matchesGoldenFile('goldens/${s.state}.png'));
    });
  }
}
