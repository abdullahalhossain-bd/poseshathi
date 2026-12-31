import 'dart:async';
import 'dart:math';
import 'package:flutter/material.dart';
import 'core.dart';

/// নির্দেশ অনুযায়ী কাকে কী করতে হবে তা কোণায় নড়াচড়া করে দেখায়।
enum Move { level, lower, raise, faceDown, panLeft, panRight, back, closer, aside, chin, turn }

/// Hints.kt-এর লেখা থেকে নড়াচড়াটা চেনা। পোজের হাত-পায়ের নির্দেশে null।
/// ক্রম জরুরি: "নামিয়ে সোজা ধরুন"-এ আগে নামানো, পরে সোজা।
Move? moveFor(String? hint) {
  if (hint == null) return null;
  bool has(String s) => hint.contains(s);
  if (has('নামিয়ে') || has('নিচু হয়ে বসুন') || (has('নিচে নামান') && !has('ফোনের মুখ'))) return Move.lower;
  if (has('উচ্চতায় তুলে') || has('ওপরে তুলুন') || has('ওপরে তাক করুন')) return Move.raise;
  if (has('ফোনের মুখ')) return Move.faceDown;
  if (has('সোজা করে')) return Move.level;
  if (has('বামে ঘোরান')) return Move.panLeft;
  if (has('ডানে ঘোরান')) return Move.panRight;
  if (has('পিছিয়ে') || has('পেছনে যান') || has('পুরো বাইক')) return Move.back;
  if (has('কাছে')) return Move.closer;
  if (has('মুখ একটু নিচু')) return Move.chin;
  if (has('আলো')) return Move.turn;
  if (has('সরে দাঁড়ান') || has('ঘিঞ্জি') || has('মিশে')) return Move.aside;
  return null;
}

class CoachAnim extends StatefulWidget {
  const CoachAnim(this.ui, {super.key, this.selfie = false});
  final PoseUiState ui;
  final bool selfie;
  @override
  State<CoachAnim> createState() => _CoachAnimState();
}

class _CoachAnimState extends State<CoachAnim> {
  Move? shown;
  bool done = false; // "ঠিক হয়েছে" দেখানো হচ্ছে
  Timer? timer;

  @override
  void initState() {
    super.initState();
    shown = moveFor(widget.ui.hintText);
  }

  @override
  void didUpdateWidget(CoachAnim old) {
    super.didUpdateWidget(old);
    final next = moveFor(widget.ui.hintText);
    if (next != null) {
      timer?.cancel();
      shown = next;
      done = false;
    } else if (shown != null && !done) {
      // নির্দেশ চলে গেছে। মাপে ঠিক থাকলেই ✓, ছেড়ে দেওয়া নির্দেশে নয়।
      if (_fixed(shown!)) {
        done = true;
        timer = Timer(const Duration(milliseconds: 1200), () {
          if (mounted) setState(() => shown = null);
        });
      } else {
        shown = null;
      }
    }
  }

  @override
  void dispose() {
    timer?.cancel();
    super.dispose();
  }

  bool get _rollOk => widget.ui.roll != null && widget.ui.roll!.abs() <= 12;
  bool get _pitchOk {
    final p = widget.ui.pitch;
    if (p == null) return false;
    return widget.selfie ? p >= -10 && p <= 30 : p.abs() <= 25;
  }

  bool _fixed(Move m) => switch (m) {
    Move.level => _rollOk,
    Move.lower || Move.raise => _pitchOk && widget.ui.overlayPoints.isNotEmpty,
    // বাকিগুলোর মাপ এখানে নেই; ছবিতে কেউ থাকলে ঠিক হয়েছে ধরা হয়।
    _ => widget.ui.overlayPoints.isNotEmpty,
  };

  @override
  Widget build(BuildContext context) {
    final m = shown;
    if (m == null) return const SizedBox();
    final who = widget.selfie
        ? 'আপনি'
        : (m == Move.chin || m == Move.turn || m == Move.aside) ? 'পোজদাতা' : 'ক্যামেরাম্যান';
    return Container(
      width: 112, padding: const EdgeInsets.all(8),
      decoration: BoxDecoration(color: elevated.withOpacity(.9), borderRadius: BorderRadius.circular(12),
          border: Border.all(color: done ? success : warning, width: 2)),
      child: Column(mainAxisSize: MainAxisSize.min, children: done
          ? const [Icon(Icons.check_circle, color: success, size: 56), Text('ঠিক হয়েছে')]
          : [
              Text(who, style: const TextStyle(fontSize: 12, color: muted)),
              SizedBox(width: 92, height: 72, child: _Loop(m)),
              Text(_label(m), textAlign: TextAlign.center, style: const TextStyle(fontSize: 13)),
              ..._meter(m),
            ]),
    );
  }

  /// ফোন নাড়ানোর সাথে সাথে বদলায়, তাই বোঝা যায় ঠিক দিকে যাচ্ছে কিনা।
  List<Widget> _meter(Move m) {
    final roll = m == Move.level;
    if (!roll && m != Move.lower && m != Move.raise) return const [];
    final value = roll ? widget.ui.roll : widget.ui.pitch;
    if (value == null) return const [];
    final ok = roll ? _rollOk : _pitchOk;
    return [
      const SizedBox(height: 6),
      // ডটটা মাঝের দাগে আনতে হবে।
      SizedBox(width: 92, height: 14, child: Stack(alignment: Alignment.center, children: [
        Container(height: 2, color: muted),
        Container(width: 2, height: 14, color: ink),
        AnimatedAlign(
          duration: const Duration(milliseconds: 150),
          alignment: Alignment((value / 45).clamp(-1.0, 1.0).toDouble(), 0),
          child: Container(width: 12, height: 12,
              decoration: BoxDecoration(color: ok ? success : warning, shape: BoxShape.circle))),
      ])),
      Text('${value.abs().round()}°', style: TextStyle(fontSize: 12, color: ok ? success : warning)),
    ];
  }

  String _label(Move m) => switch (m) {
    Move.level => 'ডটটা মাঝে আনুন',
    Move.lower => 'ফোন নিচে নামান',
    Move.raise => 'ফোন ওপরে তুলুন',
    Move.faceDown => 'ফোনের মাথা সামনে ঝোঁকান',
    Move.panLeft => 'বামে ঘোরান',
    Move.panRight => 'ডানে ঘোরান',
    Move.back => 'এক পা পেছনে যান',
    Move.closer => 'এক পা সামনে যান',
    Move.aside => 'একপাশে সরুন',
    Move.chin => 'থুতনি একটু নামান',
    Move.turn => 'আলোর দিকে ঘুরুন',
  };
}

class _Loop extends StatefulWidget {
  const _Loop(this.move);
  final Move move;
  @override
  State<_Loop> createState() => _LoopState();
}

class _LoopState extends State<_Loop> with SingleTickerProviderStateMixin {
  late final AnimationController c =
      AnimationController(vsync: this, duration: const Duration(milliseconds: 1300))..repeat();

  @override
  void dispose() {
    c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => AnimatedBuilder(animation: c, builder: (_, __) {
    // শুরুতে থামে, নড়ে, শেষে থামে: কোথা থেকে কোথায় যেতে হবে বোঝা যায়।
    final t = Curves.easeInOut.transform(((c.value - .15) / .65).clamp(0.0, 1.0).toDouble());
    const phone = Icon(Icons.smartphone, size: 46, color: ink);
    const person = Icon(Icons.accessibility_new, size: 46, color: ink);
    Widget arrow(IconData i) => Icon(i, size: 26, color: warning);
    Widget beside(Widget main, IconData i) => Row(mainAxisAlignment: MainAxisAlignment.center, children: [main, arrow(i)]);
    Matrix4 depth() => Matrix4.identity()..setEntry(3, 2, .012);
    switch (widget.move) {
      case Move.level:
        return Center(child: Transform.rotate(angle: (1 - t) * pi / 7, child: phone));
      case Move.lower:
        return beside(Transform.translate(offset: Offset(0, -12 + 24 * t), child: phone), Icons.arrow_downward);
      case Move.raise:
        return beside(Transform.translate(offset: Offset(0, 12 - 24 * t), child: phone), Icons.arrow_upward);
      case Move.faceDown:
        return beside(Transform(alignment: Alignment.bottomCenter, transform: depth()..rotateX(-.9 * t), child: phone),
            Icons.south);
      case Move.panLeft:
      case Move.panRight:
        final sign = widget.move == Move.panLeft ? -1.0 : 1.0;
        return Column(mainAxisAlignment: MainAxisAlignment.center, children: [
          Transform(alignment: Alignment.center, transform: depth()..rotateY(-sign * .8 * t), child: phone),
          arrow(sign < 0 ? Icons.arrow_back : Icons.arrow_forward),
        ]);
      case Move.back:
        return beside(Transform.scale(scale: 1.15 - .5 * t, child: person), Icons.keyboard_double_arrow_down);
      case Move.closer:
        return beside(Transform.scale(scale: .65 + .5 * t, child: person), Icons.keyboard_double_arrow_up);
      case Move.aside:
        return Column(mainAxisAlignment: MainAxisAlignment.center, children: [
          Transform.translate(offset: Offset(-20 + 40 * t, 0), child: person),
          arrow(Icons.arrow_forward),
        ]);
      case Move.chin:
        return beside(Transform.rotate(angle: .45 * t, child: const Icon(Icons.face, size: 46, color: ink)),
            Icons.south);
      case Move.turn:
        return beside(Transform(alignment: Alignment.center, transform: depth()..rotateY(pi * .5 * t), child: person),
            Icons.wb_sunny);
    }
  });
}
