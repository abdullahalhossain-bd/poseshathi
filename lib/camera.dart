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
  bool showTools = false;
  bool showGhost = true;
  bool flipGhost = false;
  double ghostOpacity = .55;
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
      ghostOpacity = (opacity ?? .55).clamp(.10, .95).toDouble();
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
      if (mounted) {
        setState(() {
          lens = next;
          zoom = 1;
          flash = false;
          torch = false;
        });
      }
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
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(behavior: SnackBarBehavior.floating, content: Text('এই ক্যামেরায় ফ্ল্যাশ নেই')),
        );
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
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(behavior: SnackBarBehavior.floating, content: Text('এই ক্যামেরায় টর্চ নেই')),
        );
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
      backgroundColor: surface,
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(20))),
      builder: (sheetContext) => StatefulBuilder(builder: (context, updateSheet) {
        return SafeArea(
          child: Padding(
            padding: const EdgeInsets.fromLTRB(20, 14, 20, 24),
            child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
              Center(
                child: Container(
                  width: 36,
                  height: 4,
                  margin: const EdgeInsets.only(bottom: 14),
                  decoration: BoxDecoration(color: muted.withOpacity(.5), borderRadius: BorderRadius.circular(2)),
                ),
              ),
              const Text('ক্যামেরা ও পোজ সেটিংস', style: TextStyle(fontSize: 18, fontWeight: FontWeight.bold)),
              const SizedBox(height: 12),
              Text('এক্সপোজার ধাপ  ${exposure.round()}'),
              Slider(
                min: -4,
                max: 4,
                divisions: 8,
                value: exposure,
                onChanged: (v) async {
                  updateSheet(() => exposure = v);
                  setState(() {});
                  try {
                    await engine.setExposure(v.round());
                    await Store.p.setDouble('cameraExposure', v);
                  } catch (e) {
                    _fail(e);
                  }
                },
              ),
              Text('ঘোস্টের স্বচ্ছতা  ${(ghostOpacity * 100).round()}%'),
              Slider(
                min: .10,
                max: .95,
                divisions: 17,
                value: ghostOpacity,
                onChanged: (v) {
                  updateSheet(() => ghostOpacity = v);
                  setState(() {});
                  Store.p.setDouble('ghostOpacity', v);
                },
              ),
              Text('ঘোস্টের আকার  ${(ghostScale * 100).round()}%'),
              Slider(
                min: .70,
                max: 1.30,
                divisions: 12,
                value: ghostScale,
                onChanged: (v) {
                  updateSheet(() => ghostScale = v);
                  setState(() {});
                  Store.p.setDouble('ghostScale', v);
                },
              ),
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                title: const Text('আউটলাইন দেখান'),
                value: showGhost,
                onChanged: (v) {
                  updateSheet(() => showGhost = v);
                  setState(() {});
                },
              ),
            ]),
          ),
        );
      }),
    );
  }

  void _openPosePreview() {
    showDialog<void>(
      context: context,
      builder: (c) => Dialog(
        backgroundColor: Colors.black87,
        insetPadding: const EdgeInsets.all(20),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20)),
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 12, 8, 8),
            child: Row(children: [
              Expanded(child: Text(widget.pose.name, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600))),
              IconButton(icon: const Icon(Icons.close), onPressed: () => Navigator.pop(c)),
            ]),
          ),
          ConstrainedBox(
            constraints: const BoxConstraints(maxHeight: 460),
            child: Padding(
              padding: const EdgeInsets.fromLTRB(12, 0, 12, 16),
              child: ClipRRect(borderRadius: BorderRadius.circular(14), child: widget.pose.figure()),
            ),
          ),
        ]),
      ),
    );
  }

  void _on(PoseUiState s) {
    if (busy) return;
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
      await Navigator.push(
        context,
        MaterialPageRoute(
          builder: (_) => ReviewScreen(
            engine,
            shots,
            halfBody: widget.pose.half,
            lowAngle: lowAngle,
            selfie: widget.selfie,
          ),
        ),
      );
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
    if (!showGhost) return const SizedBox();
    final frame = photoFrame(widget.pose);
    if (frame != null) {
      Widget overlay = Opacity(
        opacity: ghostOpacity.clamp(0.0, 1.0).toDouble(),
        child: Transform.scale(scale: ghostScale, child: frame),
      );
      if (flipGhost) overlay = Transform.flip(flipX: true, child: overlay);
      return SizedBox.expand(child: overlay);
    }
    if (widget.selfie) return const SizedBox();
    final rect = ghostRect(widget.pose, ui.overlayPoints, size, lens == 'front');
    if (rect == null) {
      Widget fig = Opacity(
        opacity: ghostOpacity.clamp(0.0, 1.0).toDouble(),
        child: Transform.scale(scale: ghostScale, child: widget.pose.figure(opacity: 1)),
      );
      if (flipGhost) fig = Transform.flip(flipX: true, child: fig);
      return Padding(padding: const EdgeInsets.fromLTRB(32, 48, 32, 110), child: fig);
    }
    Widget positioned = Opacity(
      opacity: ghostOpacity.clamp(0.0, 1.0).toDouble(),
      child: Transform.scale(scale: ghostScale, child: widget.pose.figure(opacity: 1)),
    );
    if (flipGhost) positioned = Transform.flip(flipX: true, child: positioned);
    return Stack(children: [
      AnimatedPositioned.fromRect(rect: rect, duration: const Duration(milliseconds: 150), child: positioned),
    ]);
  }

  Widget _toolIcon({
    required IconData icon,
    required String tooltip,
    required VoidCallback onPressed,
    bool active = false,
  }) {
    return Container(
      margin: const EdgeInsets.only(bottom: 8),
      decoration: BoxDecoration(
        color: active ? accent.withOpacity(.88) : Colors.black.withOpacity(.34),
        shape: BoxShape.circle,
      ),
      child: IconButton(
        tooltip: tooltip,
        visualDensity: VisualDensity.compact,
        iconSize: 22,
        color: active ? bg : Colors.white,
        onPressed: onPressed,
        icon: Icon(icon),
      ),
    );
  }

  Widget _miniDot(String label, bool? ok) {
    final c = ok == null ? Colors.white54 : ok ? success : warning;
    return Row(mainAxisSize: MainAxisSize.min, children: [
      Container(width: 6, height: 6, decoration: BoxDecoration(color: c, shape: BoxShape.circle)),
      const SizedBox(width: 4),
      Text(label, style: TextStyle(fontSize: 11, color: c, fontWeight: FontWeight.w500)),
    ]);
  }

  @override
  Widget build(BuildContext context) {
    if (allowed != true) {
      return Scaffold(
        backgroundColor: Colors.black,
        appBar: AppBar(backgroundColor: Colors.black),
        body: Center(
          child: Text(
            error ?? (allowed == null ? '…' : 'ক্যামেরা অনুমতি দরকার। ফোনের সেটিংস থেকে চালু করুন।'),
            textAlign: TextAlign.center,
          ),
        ),
      );
    }

    final score = ui.scorePercent;
    final ready = ui.state == 'holding' || ui.state == 'capturing';
    final statusColor = ready ? success : warning;
    final statusText = error ??
        ui.hintText ??
        (ready
            ? (Store.flag('autoCapture', true) ? 'স্থির থাকুন, ছবি উঠছে' : 'ঠিক আছে, বোতাম চাপুন')
            : widget.selfie
                ? 'মুখ ফ্রেমে রেখে বোতাম চাপুন'
                : widget.pose.guideOnly
                    ? 'রেখার সাথে মিলিয়ে বোতাম চাপুন'
                    : 'ফ্রেমের মধ্যে আসুন');

    return Scaffold(
      backgroundColor: Colors.black,
      body: Stack(fit: StackFit.expand, children: [
        // 1. Edge-to-edge live camera preview
        Center(
          child: AspectRatio(
            aspectRatio: ui.frameAspect,
            child: GestureDetector(
              behavior: HitTestBehavior.opaque,
              onTapUp: _focusAt,
              child: Stack(key: _previewKey, fit: StackFit.expand, children: [
                widget.preview ??
                    AndroidView(
                      viewType: 'posesathi/camera_preview',
                      onPlatformViewCreated: (_) => _startEngine().catchError(_fail),
                    ),
                IgnorePointer(child: LayoutBuilder(builder: (_, box) => _ghost(box.biggest))),
                if (grid) const IgnorePointer(child: CustomPaint(painter: GridLines())),
                IgnorePointer(child: CustomPaint(painter: Dots(ui.overlayPoints, statusColor, lens == 'front'))),
              ]),
            ),
          ),
        ),

        // 2. Subtle top & bottom gradients for crisp icon readability without bulky bars
        const Positioned(
          left: 0,
          right: 0,
          top: 0,
          height: 110,
          child: IgnorePointer(
            child: DecoratedBox(
              decoration: BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.topCenter,
                  end: Alignment.bottomCenter,
                  colors: [Color(0x99000000), Colors.transparent],
                ),
              ),
            ),
          ),
        ),
        const Positioned(
          left: 0,
          right: 0,
          bottom: 0,
          height: 220,
          child: IgnorePointer(
            child: DecoratedBox(
              decoration: BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.bottomCenter,
                  end: Alignment.topCenter,
                  colors: [Color(0xB3000000), Colors.transparent],
                ),
              ),
            ),
          ),
        ),

        // 3. Top-left: minimal score ring (when active) or status pill
        SafeArea(
          child: Stack(children: [
            if (score != null)
              Positioned(
                left: 14,
                top: 10,
                child: Semantics(
                  label: 'স্কোর $score',
                  child: Container(
                    width: 54,
                    height: 54,
                    padding: const EdgeInsets.all(4),
                    decoration: BoxDecoration(color: Colors.black.withOpacity(.42), shape: BoxShape.circle),
                    child: Stack(fit: StackFit.expand, children: [
                      TweenAnimationBuilder<double>(
                        tween: Tween(end: score / 100),
                        duration: const Duration(milliseconds: 200),
                        builder: (_, v, __) => CircularProgressIndicator(
                          value: v,
                          strokeWidth: 4.5,
                          color: statusColor,
                          backgroundColor: Colors.white24,
                        ),
                      ),
                      Center(
                        child: Text(
                          ready ? '✓$score' : '$score',
                          style: const TextStyle(fontSize: 13, fontWeight: FontWeight.bold, color: Colors.white),
                        ),
                      ),
                    ]),
                  ),
                ),
              ),

            // Top-center compact coaching pill (replaces bulky opaque black card)
            Positioned(
              left: score != null ? 78 : 16,
              right: 64,
              top: 10,
              child: Semantics(
                liveRegion: true,
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
                      decoration: BoxDecoration(
                        color: Colors.black.withOpacity(.48),
                        borderRadius: BorderRadius.circular(20),
                        border: Border.all(color: Colors.white.withOpacity(.14)),
                      ),
                      child: Column(mainAxisSize: MainAxisSize.min, children: [
                        Text(
                          statusText,
                          textAlign: TextAlign.center,
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w600, color: Colors.white),
                        ),
                        if (error == null && ui.checks.length == 4) ...[
                          const SizedBox(height: 4),
                          Wrap(
                            alignment: WrapAlignment.center,
                            spacing: 10,
                            runSpacing: 2,
                            children: [
                              for (var i = 0; i < 4; i++)
                                _miniDot(const ['আলো', 'সোজা', 'ফ্রেম', 'ব্যাক'][i], ui.checks[i]),
                            ],
                          ),
                        ],
                      ]),
                    ),
                    if (lowAngle && !widget.selfie)
                      Padding(
                        padding: const EdgeInsets.only(top: 6),
                        child: Container(
                          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
                          decoration: BoxDecoration(
                            color: accent.withOpacity(.88),
                            borderRadius: BorderRadius.circular(14),
                          ),
                          child: const Text(
                            'বাইক / লো-অ্যাঙ্গেল মোড চালু',
                            style: TextStyle(fontSize: 11, fontWeight: FontWeight.w600, color: bg),
                          ),
                        ),
                      ),
                  ],
                ),
              ),
            ),

            // Top-right sleek vertical floating tool rail (matches reference professional UI)
            Positioned(
              right: 12,
              top: 10,
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  _toolIcon(
                    icon: Icons.flip,
                    tooltip: 'আউটলাইন উল্টান',
                    active: flipGhost,
                    onPressed: () => setState(() => flipGhost = !flipGhost),
                  ),
                  _toolIcon(
                    icon: flash ? Icons.flash_on : Icons.flash_off,
                    tooltip: 'ফ্ল্যাশ',
                    active: flash,
                    onPressed: _toggleFlash,
                  ),
                  _toolIcon(
                    icon: grid ? Icons.grid_on : Icons.grid_off,
                    tooltip: 'গ্রিড লাইন',
                    active: grid,
                    onPressed: _toggleGrid,
                  ),
                  _toolIcon(
                    icon: Icons.cameraswitch,
                    tooltip: 'ক্যামেরা বদলান',
                    onPressed: _switchLens,
                  ),
                  if (showTools) ...[
                    _toolIcon(
                      icon: torch ? Icons.flashlight_on : Icons.flashlight_off,
                      tooltip: 'টর্চ',
                      active: torch,
                      onPressed: _toggleTorch,
                    ),
                    if (!widget.selfie)
                      _toolIcon(
                        icon: Icons.two_wheeler,
                        tooltip: 'বাইক / লো-অ্যাঙ্গেল মোড',
                        active: lowAngle,
                        onPressed: _toggleLowAngle,
                      ),
                    _toolIcon(
                      icon: Store.flag('silent') ? Icons.volume_off : Icons.volume_up,
                      tooltip: 'নিঃশব্দ',
                      active: Store.flag('silent'),
                      onPressed: () async {
                        await Store.p.setBool('silent', !Store.flag('silent'));
                        tts?.stop();
                        if (mounted) setState(() {});
                      },
                    ),
                    _toolIcon(
                      icon: Icons.tune,
                      tooltip: 'ক্যামেরা ও পোজ সেটিংস',
                      onPressed: _openCameraControls,
                    ),
                  ],
                  GestureDetector(
                    onTap: () => setState(() => showTools = !showTools),
                    child: Container(
                      padding: const EdgeInsets.all(6),
                      decoration: BoxDecoration(color: Colors.black.withOpacity(.34), shape: BoxShape.circle),
                      child: Icon(
                        showTools ? Icons.keyboard_arrow_up : Icons.keyboard_arrow_down,
                        color: Colors.white,
                        size: 20,
                      ),
                    ),
                  ),
                ],
              ),
            ),

            // Compact tilt/coach animation card on the left only when needed
            if (Store.flag('guide', true))
              Positioned(
                left: 12,
                top: 84,
                child: IgnorePointer(child: CoachAnim(ui, selfie: widget.selfie)),
              ),

            // Bottom centered zoom pills (1×, 2×, 4×)
            Positioned(
              left: 0,
              right: 0,
              bottom: 108,
              child: Row(
                mainAxisAlignment: MainAxisAlignment.center,
                children: [
                  for (final z in const [1.0, 2.0, 4.0])
                    Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 5),
                      child: GestureDetector(
                        onTap: () => _zoom(z),
                        child: Container(
                          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
                          decoration: BoxDecoration(
                            color: (zoom - z).abs() < .05
                                ? Colors.white.withOpacity(.92)
                                : Colors.black.withOpacity(.42),
                            borderRadius: BorderRadius.circular(18),
                          ),
                          child: Text(
                            '${z.toInt()}×',
                            style: TextStyle(
                              fontSize: 12,
                              fontWeight: FontWeight.w700,
                              color: (zoom - z).abs() < .05 ? Colors.black : Colors.white,
                            ),
                          ),
                        ),
                      ),
                    ),
                ],
              ),
            ),

            // Bottom action bar: X close | shutter | signature circular pose preview ring
            Positioned(
              left: 20,
              right: 20,
              bottom: 22,
              child: Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                crossAxisAlignment: CrossAxisAlignment.center,
                children: [
                  // Close button
                  Container(
                    decoration: BoxDecoration(color: Colors.black.withOpacity(.38), shape: BoxShape.circle),
                    child: IconButton(
                      tooltip: 'বন্ধ করুন',
                      iconSize: 28,
                      color: Colors.white,
                      onPressed: () => Navigator.maybePop(context),
                      icon: const Icon(Icons.close),
                    ),
                  ),

                  // Circular Shutter button
                  Semantics(
                    button: true,
                    label: 'ছবি তুলুন',
                    child: InkWell(
                      onTap: _capture,
                      customBorder: const CircleBorder(),
                      child: Container(
                        width: 72,
                        height: 72,
                        padding: const EdgeInsets.all(5),
                        decoration: BoxDecoration(
                          shape: BoxShape.circle,
                          border: Border.all(color: Colors.white, width: 3.5),
                        ),
                        child: Container(
                          decoration: const BoxDecoration(color: Colors.white, shape: BoxShape.circle),
                          child: const Icon(Icons.camera_alt, color: Colors.black87, size: 30),
                        ),
                      ),
                    ),
                  ),

                  // Signature circular reference pose thumbnail with accent ring (tap to inspect full pose)
                  GestureDetector(
                    onTap: _openPosePreview,
                    child: Container(
                      width: 60,
                      height: 60,
                      padding: const EdgeInsets.all(3),
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        gradient: const LinearGradient(colors: [accent, Color(0xFFB35CFF)]),
                        boxShadow: [BoxShadow(color: Colors.black.withOpacity(.4), blurRadius: 8)],
                      ),
                      child: ClipOval(
                        child: Container(color: elevated, child: widget.pose.figure()),
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ]),
        ),
      ]),
    );
  }
}

/// রুল অব থার্ডস: ছবিকে সমান ৯ ভাগ করা দুইটা খাড়া আর দুইটা আড়াআড়ি রেখা।
class GridLines extends CustomPainter {
  const GridLines();
  @override
  void paint(Canvas canvas, Size s) {
    final line = Paint()..color = const Color(0x66FFFFFF)..strokeWidth = 0.8;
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
