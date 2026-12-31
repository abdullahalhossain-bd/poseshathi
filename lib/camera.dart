import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_tts/flutter_tts.dart';
import 'coach_anim.dart';
import 'core.dart';
import 'review.dart';

class CameraScreen extends StatefulWidget {
  const CameraScreen(this.pose, {super.key, this.engine, this.preview, this.selfie = false});
  final Pose pose;
  /// সেলফি: সামনের ক্যামেরা, স্কোর ছাড়া; স্থির থাকলে নিজে ছবি ওঠে।
  final bool selfie;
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
  final said = <String, int>{}; // কোন কথা কয়বার বলা হয়েছে
  DateTime lastSaid = DateTime(0);
  bool busy = false;
  bool? allowed;
  double zoom = 1;
  bool flash = false;
  bool torch = false;
  bool grid = Store.flag('grid');
  bool lowAngle = Store.flag('lowAngle');
  double ghostOpacity = .35;
  double ghostScale = 1;
  double exposure = 0;
  final GlobalKey _previewKey = GlobalKey();
  late String lens = widget.selfie ? 'front' : 'back';
  Map<String, Object> get startArgs => {
    ...widget.pose.startArgs,
    if (widget.selfie) 'lens': 'front',
    if (widget.selfie) 'guideOnly': true,
    'lowAngle': lowAngle,
  };

  @override
  void initState() {
    super.initState();
    _start();
  }

  Future<void> _loadCameraPreferences() async {
    final opacity = Store.p.getDouble('ghostOpacity');
    final scale = Store.p.getDouble('ghostScale');
    final ev = Store.p.getDouble('cameraExposure');
    if (!mounted) return;
    setState(() {
      ghostOpacity = (opacity ?? .35).clamp(.10, .90).toDouble();
      ghostScale = (scale ?? 1).clamp(.70, 1.30).toDouble();
      exposure = (ev ?? 0).clamp(-4, 4).toDouble();
    });
  }

  Future<void> _startEngine() async {
    await engine.start(startArgs);
    if (exposure.round() != 0) await engine.setExposure(exposure.round());
  }

  void _fail(Object e) {
    if (mounted) setState(() => error = e is PlatformException ? (e.message ?? e.code) : '$e');
  }

  Future<void> _start() async {
    try {
      await _loadCameraPreferences();
      if (!mounted) return;
      final ok = await engine.requestPermission();
      if (!mounted) return;
      sub = engine.states.listen(_on, onError: _fail);
      setState(() => allowed = ok);
      if (ok && widget.preview != null) await _startEngine();
    } catch (e) {
      _fail(e);
    }
  }

  Future<void> _switchLens() async {
    final next = lens == 'back' ? 'front' : 'back';
    try {
      await engine.switchLens(next);
      // নতুন ক্যামেরায় জুম আর ফ্ল্যাশ আবার শুরু থেকে।
      if (mounted) setState(() {
        lens = next;
        zoom = 1;
        flash = false;
        torch = false;
      });
    } catch (e) {
      _fail(e);
    }
  }

  Future<void> _zoom(double ratio) async {
    try {
      final used = await engine.setZoom(ratio);
      if (mounted) setState(() => zoom = used);
    } catch (e) {
      _fail(e);
    }
  }

  Future<void> _toggleFlash() async {
    try {
      final on = await engine.setFlash(!flash);
      if (!mounted) return;
      if (!flash && !on) {
        ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('এই ক্যামেরায় ফ্ল্যাশ নেই')));
      }
      setState(() => flash = on);
    } catch (e) {
      _fail(e);
    }
  }

  Future<void> _toggleTorch() async {
    try {
      final on = await engine.setTorch(!torch);
      if (!mounted) return;
      if (!torch && !on) {
        ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('এই ক্যামেরায় টর্চ নেই')));
      }
      setState(() => torch = on);
    } catch (e) {
      _fail(e);
    }
  }

  Future<void> _toggleGrid() async {
    setState(() => grid = !grid);
    await Store.p.setBool('grid', grid);
  }

  Future<void> _toggleLowAngle() async {
    if (busy) return;
    busy = true;
    setState(() => lowAngle = !lowAngle);
    try {
      await Store.p.setBool('lowAngle', lowAngle);
      if (allowed == true && mounted) {
        await engine.stop();
        await _startEngine();
        await engine.restart();
      }
    } catch (e) {
      _fail(e);
    } finally {
      busy = false;
    }
  }

  Future<void> _focusAt(TapUpDetails details) async {
    final render = _previewKey.currentContext?.findRenderObject();
    if (render is! RenderBox || !render.hasSize) return;
    final local = render.globalToLocal(details.globalPosition);
    final size = render.size;
    try {
      await engine.focusAt(
        (local.dx / size.width).clamp(0.0, 1.0),
        (local.dy / size.height).clamp(0.0, 1.0),
      );
    } catch (e) {
      _fail(e);
    }
  }

  Future<void> _openCameraControls() async {
    await showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      builder: (sheetContext) => StatefulBuilder(builder: (context, updateSheet) {
        return SafeArea(child: Padding(
          padding: const EdgeInsets.fromLTRB(20, 12, 20, 24),
          child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
            const Text('ক্যামেরা ও পোজ সেটিংস', style: TextStyle(fontSize: 18, fontWeight: FontWeight.bold)),
            const SizedBox(height: 12),
            Text('এক্সপোজার ধাপ  ${exposure.round()}'),
            Slider(min: -4, max: 4, divisions: 8, value: exposure,
              onChanged: (v) async {
                updateSheet(() => exposure = v);
                setState(() {});
                try {
                  await engine.setExposure(v.round());
                  await Store.p.setDouble('cameraExposure', v);
                } catch (e) { _fail(e); }
              }),
            Text('ঘোস্টের স্বচ্ছতা  ${(ghostOpacity * 100).round()}%'),
            Slider(min: .10, max: .90, divisions: 16, value: ghostOpacity,
              onChanged: (v) {
                updateSheet(() => ghostOpacity = v);
                setState(() {});
                Store.p.setDouble('ghostOpacity', v);
              }),
            Text('ঘোস্টের আকার  ${(ghostScale * 100).round()}%'),
            Slider(min: .70, max: 1.30, divisions: 12, value: ghostScale,
              onChanged: (v) {
                updateSheet(() => ghostScale = v);
                setState(() {});
                Store.p.setDouble('ghostScale', v);
              }),
          ]),
        ));
      }),
    );
  }

  void _on(PoseUiState s) {
    if (busy) return;
    // একই কথা এই ছবিতে সর্বোচ্চ দুইবার, আর দুই কথার মাঝে অন্তত ৪ সেকেন্ড। লেখা সবসময় দেখা যায়।
    final changed = s.hintText != spoken &&
        (said[s.hintText] ?? 0) < 2 &&
        DateTime.now().difference(lastSaid) >= const Duration(seconds: 4);
    setState(() {
      ui = s;
      error = null;
    });
    if (changed && s.hintText != null) {
      spoken = s.hintText;
      said[s.hintText!] = (said[s.hintText] ?? 0) + 1;
      lastSaid = DateTime.now();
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
      // Pause live camera/vision while ReviewScreen runs offline analysis to avoid OOM/thread contention.
      await engine.stop();
      if (!mounted) return;
      await Navigator.push(context, MaterialPageRoute(builder: (_) => ReviewScreen(engine, shots, halfBody: widget.pose.half, lowAngle: lowAngle, selfie: widget.selfie)));
      if (!mounted) return;
      spoken = null;
      said.clear();
      await _startEngine();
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

  Widget _ghost(Size size) {
    // নিজের ছবির পোজ: ছবির রেখাটাই ফ্রেম, সবসময় দেখা যায়।
    final frame = photoFrame(widget.pose);
    if (frame != null) return SizedBox.expand(child: Opacity(opacity: ghostOpacity.clamp(0.0, 1.0).toDouble(), child: Transform.scale(scale: ghostScale, child: frame)));
    final rect = ghostRect(widget.pose, ui.overlayPoints, size, lens == 'front');
    // কেউ সামনে না থাকলেও হালকা ছায়া থাকে; মানুষ পেলে তার শরীরে গিয়ে বসে।
    // সেলফিতে পুরো শরীরের ছায়া কাজে লাগে না, কোণার ছোট পোজটাই যথেষ্ট।
    if (widget.selfie) return const SizedBox();
    if (rect == null) {
      return Padding(padding: const EdgeInsets.all(32), child: Opacity(opacity: ghostOpacity, child: Transform.scale(scale: ghostScale, child: widget.pose.figure(opacity: 1))));
    }
    return Stack(children: [AnimatedPositioned.fromRect(
      rect: rect, duration: const Duration(milliseconds: 150),
      child: Opacity(opacity: ghostOpacity, child: Transform.scale(scale: ghostScale, child: widget.pose.figure(opacity: 1))))]);
  }

  /// ✓ ঠিক আছে, ✗ ঠিক করতে হবে, … এখনো মাপা হয়নি।
  Widget _check(String label, bool? ok) => Text(
    '${ok == null ? '…' : ok ? '✓' : '✗'} $label',
    style: TextStyle(fontSize: 14, color: ok == null ? muted : ok ? success : warning));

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
      Center(child: AspectRatio(aspectRatio: ui.frameAspect, child: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTapUp: _focusAt,
        child: Stack(key: _previewKey, fit: StackFit.expand, children: [
        widget.preview ?? AndroidView(viewType: 'posesathi/camera_preview',
            onPlatformViewCreated: (_) => _startEngine().catchError(_fail)),
        // ছায়াটা স্থির ফ্রেম নয়: যার ছবি উঠছে তার শরীরের মাপে ও জায়গায় বসে।
        IgnorePointer(child: LayoutBuilder(builder: (_, box) => _ghost(box.biggest))),
        if (grid) const IgnorePointer(child: CustomPaint(painter: GridLines())),
        IgnorePointer(child: CustomPaint(painter: Dots(ui.overlayPoints, color, lens == 'front'))),
      ])))),
      const Positioned(left: 8, top: 8, child: BackButton()),
      // এক চাপে কথা বন্ধ বা চালু।
      Positioned(left: 56, top: 8, child: IconButton(
        tooltip: 'নিঃশব্দ',
        icon: Icon(Store.flag('silent') ? Icons.volume_off : Icons.volume_up),
        onPressed: () async {
          await Store.p.setBool('silent', !Store.flag('silent'));
          tts?.stop();
          if (mounted) setState(() {});
        })),
      // পোজটা সবসময় ছোট করে কোণায় দেখা যায়।
      Positioned(right: 16, top: 100, child: IgnorePointer(child: Container(
        width: 112, height: 168, padding: const EdgeInsets.all(6),
        decoration: BoxDecoration(color: elevated.withOpacity(.85), borderRadius: BorderRadius.circular(12)),
        child: widget.pose.figure()))),
      // ছোট পোজের নিচে: এখন কী করতে হবে তার অ্যানিমেশন।
      if (Store.flag('guide', true)) Positioned(right: 16, top: 276,
          child: IgnorePointer(child: CoachAnim(ui, selfie: widget.selfie))),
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
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          if (error == null && ui.checks.length == 4) Padding(
            padding: const EdgeInsets.only(bottom: 8),
            child: Wrap(spacing: 14, runSpacing: 4, children: [
              for (var i = 0; i < 4; i++) _check(const ['আলো', 'ফোন সোজা', 'ফ্রেমিং', 'ব্যাকগ্রাউন্ড'][i], ui.checks[i]),
            ])),
          Text(error ?? ui.hintText ?? (ready ? (Store.flag('autoCapture', true) ? 'স্থির থাকুন, ছবি উঠছে' : 'ঠিক আছে, বোতাম চাপুন') : widget.selfie ? 'মুখ ফ্রেমে রেখে বোতাম চাপুন' : widget.pose.guideOnly ? 'রেখার সাথে মিলিয়ে দাঁড়িয়ে বোতাম চাপুন' : 'ফ্রেমের মধ্যে আসুন'), style: const TextStyle(fontSize: 20, fontWeight: FontWeight.bold)),
        ])))),
      if (lowAngle && !widget.selfie) Positioned(
        top: 100, left: 64, right: 136,
        child: IgnorePointer(child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
          decoration: BoxDecoration(color: elevated.withOpacity(.82), borderRadius: BorderRadius.circular(10),
              border: Border.all(color: accent, width: 1)),
          child: const Text('বাইক ও চাকা ফ্রেমে রাখুন (লো-অ্যাঙ্গেল)',
              textAlign: TextAlign.center, style: TextStyle(fontSize: 12, color: ink))))),
      // নিচে রাখলে শাটার বোতাম ঢেকে যায়, তাই ওপরে।
      Positioned(left: 8, top: 52, child: Row(children: [
        IconButton(tooltip: 'ফ্ল্যাশ', onPressed: _toggleFlash, isSelected: flash,
            icon: Icon(flash ? Icons.flash_on : Icons.flash_off)),
        IconButton(tooltip: 'টর্চ', onPressed: _toggleTorch, isSelected: torch,
            icon: Icon(torch ? Icons.flashlight_on : Icons.flashlight_off)),
        IconButton(tooltip: 'গ্রিড লাইন', onPressed: _toggleGrid,
            icon: Icon(grid ? Icons.grid_on : Icons.grid_off)),
        if (!widget.selfie) IconButton(
            tooltip: 'বাইক / লো-অ্যাঙ্গেল মোড',
            onPressed: _toggleLowAngle,
            isSelected: lowAngle,
            color: lowAngle ? accent : null,
            icon: const Icon(Icons.two_wheeler)),
        IconButton(tooltip: 'ক্যামেরা ও পোজ সেটিংস', onPressed: _openCameraControls,
            icon: const Icon(Icons.tune)),
      ])),
      Positioned(left: 12, top: 100, child: Column(children: [
        for (final z in const [1.0, 2.0, 4.0]) Padding(
          padding: const EdgeInsets.only(bottom: 4),
          child: ChoiceChip(
            label: Text('${z.toInt()}×'), showCheckmark: false,
            selected: (zoom - z).abs() < .05, onSelected: (_) => _zoom(z))),
      ])),
      Positioned(right: 16, bottom: 32, child: IconButton(
        tooltip: 'ক্যামেরা বদলান', onPressed: _switchLens, icon: const Icon(Icons.cameraswitch))),
      Positioned(left: 0, right: 0, bottom: 24, child: Center(child: IconButton.filled(
        tooltip: 'ছবি তুলুন', iconSize: 48,
        style: IconButton.styleFrom(backgroundColor: ink, foregroundColor: bg),
        onPressed: _capture, icon: const Icon(Icons.camera_alt)))),
    ])));
  }
}

/// রুল অব থার্ডস: ছবিকে সমান ৯ ভাগ করা দুইটা খাড়া আর দুইটা আড়াআড়ি রেখা।
class GridLines extends CustomPainter {
  const GridLines();
  @override
  void paint(Canvas canvas, Size s) {
    final line = Paint()..color = const Color(0x88FFFFFF)..strokeWidth = 1;
    for (final f in const [1 / 3, 2 / 3]) {
      canvas.drawLine(Offset(s.width * f, 0), Offset(s.width * f, s.height), line);
      canvas.drawLine(Offset(0, s.height * f), Offset(s.width, s.height * f), line);
    }
  }
  @override
  bool shouldRepaint(GridLines old) => false;
}

class Dots extends CustomPainter {
  Dots(this.points, this.color, this.mirror);
  final bool mirror;
  final List<Offset> points;
  final Color color;
  @override
  void paint(Canvas canvas, Size s) {
    final paint = Paint()..color = color;
    for (final p in points) {
      if (p.dx < 0 || p.dx > 1 || p.dy < 0 || p.dy > 1) continue; // ছবির বাইরের পয়েন্ট
      canvas.drawCircle(Offset((mirror ? 1 - p.dx : p.dx) * s.width, p.dy * s.height), 4, paint);
    }
  }
  @override
  bool shouldRepaint(Dots old) => old.points != points || old.color != color || old.mirror != mirror;
}
