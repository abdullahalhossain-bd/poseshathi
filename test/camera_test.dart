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
  int? lastExposure;
  Offset? lastFocus;
  @override
  Future<void> setExposure(int value) async { lastExposure = value; }
  @override
  Future<void> focusAt(double x, double y) async { lastFocus = Offset(x, y); }
  @override
  Future<List<String>> capture() => Completer<List<String>>().future;
}

void main() {
  setUp(() async {
    SharedPreferences.setMockInitialValues({'silent': true});
    Store.p = await SharedPreferences.getInstance();
  });
  testWidgets('camera controls expose overlay and exposure adjustments', (t) async {
    final engine = One(samples.first);
    await t.pumpWidget(MaterialApp(theme: theme, home: CameraScreen(poses.first, engine: engine, preview: const SizedBox())));
    await t.pump();
    await t.tap(find.byTooltip('ক্যামেরা ও পোজ সেটিংস'));
    await t.pumpAndSettle();
    expect(find.text('ক্যামেরা ও পোজ সেটিংস'), findsOneWidget);
    expect(find.textContaining('এক্সপোজার ধাপ'), findsOneWidget);
    expect(find.textContaining('ঘোস্টের স্বচ্ছতা'), findsOneWidget);
    expect(find.textContaining('ঘোস্টের আকার'), findsOneWidget);
    expect(find.byType(Slider), findsNWidgets(3));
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
