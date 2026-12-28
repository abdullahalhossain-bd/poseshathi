import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_tts/flutter_tts.dart';
import 'core.dart';
import 'review.dart';

class CameraScreen extends StatefulWidget {
  const CameraScreen(this.pose, {super.key, this.engine, this.preview});
  final Pose pose;
  final Engine? engine;
  final Widget? preview; // test-এ native view-র বদলে
  @override
  State<CameraScreen> createState() => _CameraState();
}

class _CameraState extends State<CameraScreen> {
  late final Engine engine = widget.engine ?? Engine();
  StreamSubscription<PoseUiState>? sub;
  FlutterTts? tts;
  PoseUiState ui = samples.first;
  String? error, spoken;
  bool busy = false;
  bool? allowed;
  String lens = 'back';

  @override
  void initState() {
    super.initState();
    _start();
  }

  void _fail(Object e) {
    if (mounted) setState(() => error = e is PlatformException ? (e.message ?? e.code) : '$e');
  }

  Future<void> _start() async {
    try {
      final ok = await engine.requestPermission();
      if (!mounted) return;
      sub = engine.states.listen(_on, onError: _fail);
      setState(() => allowed = ok);
      if (ok && widget.preview != null) await engine.start(widget.pose.startArgs);
    } catch (e) {
      _fail(e);
    }
  }

  Future<void> _switchLens() async {
    final next = lens == 'back' ? 'front' : 'back';
    try {
      await engine.switchLens(next);
      if (mounted) setState(() => lens = next);
    } catch (e) {
      _fail(e);
    }
  }

  void _on(PoseUiState s) {
    if (busy) return;
    final changed = s.hintText != spoken;
    setState(() {
      ui = s;
      error = null;
    });
    if (changed && s.hintText != null) {
      spoken = s.hintText;
      if (Store.flag('silent') || !Store.flag('voice', true)) {
        HapticFeedback.mediumImpact();
      } else if (widget.engine == null) {
        (tts ??= FlutterTts()..setLanguage('bn-BD')).speak(s.hintText!);
      }
    }
    if (s.state == 'capturing') _capture();
  }

  Future<void> _capture() async {
    if (busy || allowed != true) return;
    busy = true;
    try {
      final shots = await engine.capture();
      HapticFeedback.heavyImpact();
      SystemSound.play(SystemSoundType.click);
      if (!mounted || shots.isEmpty) return;
      tts?.stop();
      await Navigator.push(context, MaterialPageRoute(builder: (_) => ReviewScreen(engine, shots)));
      spoken = null;
      await engine.restart();
    } catch (e) {
      _fail(e);
    } finally {
      busy = false;
    }
  }

  @override
  void dispose() {
    sub?.cancel();
    tts?.stop();
    engine.stop();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    if (allowed != true) {
      return Scaffold(appBar: AppBar(), body: Center(child: Text(
        error ?? (allowed == null ? '…' : 'ক্যামেরা অনুমতি দরকার। ফোনের সেটিংস থেকে চালু করুন।'),
        textAlign: TextAlign.center)));
    }
    final score = ui.scorePercent;
    final ready = ui.state == 'holding' || ui.state == 'capturing';
    final color = ready ? success : warning;
    return Scaffold(body: SafeArea(child: Stack(fit: StackFit.expand, children: [
      Center(child: AspectRatio(aspectRatio: ui.frameAspect, child: Stack(fit: StackFit.expand, children: [
        widget.preview ?? AndroidView(viewType: 'posesathi/camera_preview',
            onPlatformViewCreated: (_) => engine.start(widget.pose.startArgs).catchError(_fail)),
        IgnorePointer(child: Padding(padding: const EdgeInsets.all(32), child: widget.pose.figure(opacity: .4))),
        IgnorePointer(child: CustomPaint(painter: Dots(ui.overlayPoints, color, lens == 'front'))),
      ]))),
      const Positioned(left: 8, top: 8, child: BackButton()),
      if (score != null) Positioned(right: 16, top: 16, child: Semantics(
        label: 'স্কোর $score',
        child: SizedBox.square(dimension: 72, child: Stack(fit: StackFit.expand, children: [
          TweenAnimationBuilder<double>(
            tween: Tween(end: score / 100), duration: const Duration(milliseconds: 200),
            builder: (_, v, __) => CircularProgressIndicator(value: v, strokeWidth: 6, color: color, backgroundColor: bg)),
          Center(child: Text(ready ? '✓ $score' : '$score', style: const TextStyle(fontSize: 20, fontWeight: FontWeight.bold))),
        ])))),
      Positioned(left: 16, right: 16, bottom: 120, child: Semantics(liveRegion: true, child: Container(
        padding: const EdgeInsets.all(16),
        decoration: BoxDecoration(color: elevated.withOpacity(.9), borderRadius: BorderRadius.circular(12)),
        child: Text(error ?? ui.hintText ?? (ready ? 'স্থির থাকুন' : 'ফ্রেমের মধ্যে আসুন'), style: const TextStyle(fontSize: 20, fontWeight: FontWeight.bold))))),
      Positioned(right: 16, bottom: 32, child: IconButton(
        tooltip: 'ক্যামেরা বদলান', onPressed: _switchLens, icon: const Icon(Icons.cameraswitch))),
      Positioned(left: 0, right: 0, bottom: 24, child: Center(child: IconButton.filled(
        tooltip: 'ছবি তুলুন', iconSize: 48,
        style: IconButton.styleFrom(backgroundColor: ink, foregroundColor: bg),
        onPressed: _capture, icon: const Icon(Icons.camera_alt)))),
    ])));
  }
}

class Dots extends CustomPainter {
  Dots(this.points, this.color, this.mirror);
  final bool mirror;
  final List<Offset> points;
  final Color color;
  @override
  void paint(Canvas canvas, Size s) {
    for (final p in points) {
      canvas.drawCircle(Offset((mirror ? 1 - p.dx : p.dx) * s.width, p.dy * s.height), 4, Paint()..color = color);
    }
  }
  @override
  bool shouldRepaint(Dots old) => old.points != points || old.color != color || old.mirror != mirror;
}
