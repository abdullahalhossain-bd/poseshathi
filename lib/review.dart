import 'dart:convert';
import 'dart:io';
import 'dart:ui' as ui;
import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:image_picker/image_picker.dart';
import 'package:path_provider/path_provider.dart';
import 'package:share_plus/share_plus.dart';
import 'core.dart';
import 'report.dart';
import 'suggest.dart';

class ReviewScreen extends StatefulWidget {
  const ReviewScreen(
    this.engine,
    this.shots, {
    super.key,
    this.halfBody = false,
    this.lowAngle = false,
    this.selfie = false,
  });
  final Engine engine;
  final List<String> shots; // প্রথমটি সেরা
  final bool halfBody;
  final bool lowAngle;
  final bool selfie;
  @override
  State<ReviewScreen> createState() => _ReviewState();
}

class _ReviewState extends State<ReviewScreen> {
  int i = 0;
  String? get current => widget.shots.isEmpty ? null : widget.shots[i];
  final reports = <String, String>{}; // ছবি -> ফলাফল
  int? picked; // পোস্টের জন্য পরামর্শ
  String why = '';

  @override
  void initState() {
    super.initState();
    _initChecks();
  }

  Future<void> _initChecks() async {
    // Run sequentially so extractPose and suggest do not compete for MediaPipe/RAM on low-memory devices.
    await check();
    if (mounted && Store.flag('suggest', true)) await suggest();
  }

  Future<void> suggest() async {
    if (widget.shots.isEmpty) return;
    try {
      final best = await suggestBest(widget.engine, widget.shots);
      if (!mounted) return;
      setState(() {
        picked = best.index;
        why = best.why;
        i = best.index;
      });
      check();
    } catch (_) {
      // পরামর্শ না পাওয়া গেলে ছবিগুলো আগের মতোই দেখা যায়।
    }
  }

  Future<void> check() async {
    final path = current;
    if (path == null || reports.containsKey(path)) return;
    reports[path] = 'ছবি যাচাই হচ্ছে…';
    String result;
    try {
      final data = jsonDecode(await widget.engine.extractPose(path)) as Map<String, dynamic>;
      final found = photoProblems(data['points'] as List, (data['aspect'] as num).toDouble(), halfBody: widget.halfBody, lowAngle: widget.lowAngle, selfie: widget.selfie);
      result = found.isEmpty ? '✓ বড় কোনো ভুল ধরা পড়েনি' : found.map((p) => '• $p').join('\n');
    } catch (_) {
      result = 'শরীর যথেষ্ট দেখা যায়নি, তাই যাচাই করা গেল না';
    }
    if (mounted) setState(() => reports[path] = result);
  }

  Future<void> save() async {
    var msg = 'সেভ হয়েছে';
    try {
      await widget.engine.save(current!);
      // capture folder পরে মুছে যায়, তাই Library-র জন্য আলাদা কপি।
      final dir = await getApplicationDocumentsDirectory();
      final kept = await File(current!).copy('${dir.path}/${DateTime.now().microsecondsSinceEpoch}.jpg');
      await Store.add('photos', [kept.path]);
    } catch (_) {
      msg = 'সেভ করা যায়নি। স্টোরেজ ও অনুমতি দেখুন।';
    }
    if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(msg)));
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('সেরা ছবি')),
    body: SafeArea(child: Padding(padding: const EdgeInsets.all(16), child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        Expanded(child: photo(current)),
        const SizedBox(height: 12),
        Row(mainAxisAlignment: MainAxisAlignment.center, children: [
          for (var n = 0; n < widget.shots.length; n++)
            Padding(padding: const EdgeInsets.all(4), child: InkWell(
              onTap: () {
                setState(() => i = n);
                check();
              },
              child: SizedBox(width: 56, height: 72, child: photo(widget.shots[n])))),
        ]),
        if (picked != null) Padding(padding: const EdgeInsets.only(top: 8), child: Text(
            '★ পোস্টের জন্য ${picked! + 1} নম্বর ছবিটা নিন\n$why',
            style: const TextStyle(fontWeight: FontWeight.w600))),
        Padding(padding: const EdgeInsets.symmetric(vertical: 8), child: Text(reports[current] ?? '')),
        FilledButton(onPressed: current == null ? null : save, child: const Text('সেভ করুন')),
        Row(children: [
          Expanded(child: TextButton(onPressed: () => Navigator.pop(context), child: const Text('আবার তুলুন'))),
          Expanded(child: TextButton(
            onPressed: current == null ? null : () => Share.shareXFiles([XFile(current!)]),
            child: const Text('শেয়ার'))),
          Expanded(child: TextButton(
            onPressed: current == null ? null : () => Navigator.push(context,
                MaterialPageRoute(builder: (_) => CompareScreen(current!))),
            child: const Text('আগে/পরে'))),
        ]),
      ]))),
  );
}

class CompareScreen extends StatefulWidget {
  const CompareScreen(this.after, {super.key});
  final String after;
  @override
  State<CompareScreen> createState() => _CompareState();
}

class _CompareState extends State<CompareScreen> {
  final card = GlobalKey();
  String? before;
  bool consent = false;

  Future<void> share() async {
    final box = card.currentContext!.findRenderObject() as RenderRepaintBoundary;
    final img = await box.toImage(pixelRatio: 3);
    final data = await img.toByteData(format: ui.ImageByteFormat.png);
    final file = File('${(await getTemporaryDirectory()).path}/compare.png');
    await file.writeAsBytes(data!.buffer.asUint8List());
    await Share.shareXFiles([XFile(file.path)]);
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('আগে আর পরে')),
    body: ListView(padding: const EdgeInsets.all(16), children: [
      RepaintBoundary(key: card, child: SizedBox(height: 320, child: Row(children: [
        Expanded(child: photo(before)), const SizedBox(width: 8), Expanded(child: photo(widget.after)),
      ]))),
      TextButton(onPressed: () async {
        final x = await ImagePicker().pickImage(source: ImageSource.gallery);
        if (x != null && mounted) setState(() => before = x.path);
      }, child: const Text('আগের ছবি বাছুন')),
      CheckboxListTile(value: consent, onChanged: (v) => setState(() => consent = v!),
        title: const Text('ছবিতে যিনি আছেন, তাঁর অনুমতি আছে')),
      FilledButton(onPressed: consent && before != null ? share : null, child: const Text('শেয়ার করুন')),
    ]),
  );
}
