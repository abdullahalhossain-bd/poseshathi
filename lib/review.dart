import 'dart:io';
import 'dart:ui' as ui;
import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:image_picker/image_picker.dart';
import 'package:path_provider/path_provider.dart';
import 'package:share_plus/share_plus.dart';
import 'core.dart';

class ReviewScreen extends StatefulWidget {
  const ReviewScreen(this.engine, this.shots, {super.key});
  final Engine engine;
  final List<String> shots; // প্রথমটি সেরা
  @override
  State<ReviewScreen> createState() => _ReviewState();
}

class _ReviewState extends State<ReviewScreen> {
  int i = 0;
  String? get current => widget.shots.isEmpty ? null : widget.shots[i];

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
              onTap: () => setState(() => i = n),
              child: SizedBox(width: 56, height: 72, child: photo(widget.shots[n])))),
        ]),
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
