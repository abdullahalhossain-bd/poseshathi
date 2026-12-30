import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:image_picker/image_picker.dart';
import 'camera.dart';
import 'core.dart';

/// পোশাক আর জায়গা দেখে হাফ না ফুল, আর কোন পোজ। এগুলো ফটোগ্রাফির সাধারণ রীতি থেকে
/// হাতে লেখা নিয়ম, AI মডেলের বিচার নয়।
/// হাতের ভঙ্গির ক্রম: 0 কোমরে হাত, 1 মাথা ছোঁয়া, 2 হাত ভাঁজ, 3 খোলা হাত, 4 চিবুকে হাত,
/// 5 সোজা, 6 দুই হাত উপরে।
const dresses = {
  'পাঞ্জাবি': (full: 1, arms: [5, 2, 4]),
  'শার্ট / টি-শার্ট': (full: -1, arms: [2, 0, 1]),
  'স্যুট / ব্লেজার': (full: 1, arms: [2, 5, 4]),
  'শাড়ি': (full: 2, arms: [0, 5, 4]),
  'থ্রি-পিস / গাউন': (full: 2, arms: [5, 4, 3]),
};
const places = {
  'প্রকৃতি / খোলা জায়গা': (full: 1, arms: [3, 6]),
  'রাস্তা / শহর': (full: 0, arms: [2, 1]),
  'ঘরের ভেতর': (full: -1, arms: [4, 2]),
  'অনুষ্ঠান': (full: 0, arms: [5, 0]),
};

({bool half, List<String> why, List<Pose> picks}) advise(
    String dress, String place, {bool busy = false, bool selfie = false, bool? half}) {
  final d = dresses[dress]!, p = places[place]!;
  final score = d.full + p.full - (busy ? 2 : 0);
  final recommended = selfie || score <= 0;
  final useHalf = half ?? recommended;
  final why = <String>[
    if (selfie) 'সেলফিতে কোমর পর্যন্ত ছবিই ভালো আসে',
    if (!selfie && busy) 'পেছনটা অগোছালো, হাফ ছবিতে কম দেখা যাবে',
    if (!selfie && d.full > 0) '$dress পুরোটা দেখালে ভালো লাগে',
    if (!selfie && d.full < 0) '$dress-এ হাফ ছবিতে মুখ বেশি ফুটে ওঠে',
    if (!selfie && p.full > 0) 'খোলা জায়গা, পুরো ছবিতে চারপাশটাও আসবে',
    if (!selfie && p.full < 0) 'ঘরের ভেতর জায়গা কম, হাফ ছবি সহজ',
  ];
  final arms = [...d.arms, ...p.arms];
  // হাত ছড়ানো বা উপরে তোলা পোজ হাফ ফ্রেমে কেটে যায়।
  if (useHalf) arms.removeWhere((a) => a == 3 || a == 6);
  // ফর্মাল পোশাকে পা সোজা, বাকিতে একটু ভঙ্গি। পোজ i-তে হাত (i-1)%7, পা (i-1)%3।
  final legs = dress.startsWith('শার্ট') ? const [1, 2, 0] : const [0, 2, 1];
  final picks = <Pose>[];
  for (final arm in arms.toSet().take(4)) {
    final i = poses.indexWhere((x) => (x.id - 1) % 7 == arm && (x.id - 1) % 3 == legs.first);
    final pose = i >= 0 ? poses[i] : poses.firstWhere((x) => (x.id - 1) % 7 == arm);
    picks.add(useHalf ? pose.asHalf : pose);
  }
  return (half: useHalf, why: why, picks: picks);
}

class AdvisorScreen extends StatefulWidget {
  const AdvisorScreen({super.key, this.selfie = false});
  final bool selfie;
  @override
  State<AdvisorScreen> createState() => _AdvisorState();
}

class _AdvisorState extends State<AdvisorScreen> {
  String? dress, place, note;
  bool busy = false, checking = false;
  bool? half; // null = পরামর্শ অনুযায়ী

  /// জায়গাটার একটা ছবি তুলে পেছনটা অগোছালো কিনা আর পোশাক মিশে যাচ্ছে কিনা দেখা।
  Future<void> checkPlace() async {
    setState(() => checking = true);
    String result;
    var messy = false;
    try {
      final engine = Engine();
      if (!await engine.requestPermission()) throw StateError('permission');
      final x = await ImagePicker().pickImage(source: ImageSource.camera);
      if (x == null) return;
      final found = (jsonDecode(await engine.suggest([x.path])) as List).first as Map<String, dynamic>;
      final bad = (found['bad'] as List).cast<String>();
      final good = (found['good'] as List).cast<String>();
      messy = bad.any((b) => b.contains('অগোছালো') || b.contains('খুঁটি'));
      final blends = bad.any((b) => b.contains('মিশে'));
      result = blends
          ? 'পোশাকের রং পেছনের সাথে মিশে যাচ্ছে, অন্য রঙের সামনে দাঁড়ান'
          : messy
              ? 'পেছনটা অগোছালো'
              : good.any((g) => g.contains('পরিষ্কার'))
                  ? 'পেছনটা পরিষ্কার'
                  : 'পেছনটা বোঝা গেল না। মানুষসহ ছবি তুলুন।';
    } catch (_) {
      result = 'জায়গাটা যাচাই করা গেল না';
    } finally {
      if (mounted) setState(() => checking = false);
    }
    if (mounted) setState(() {
      note = result;
      this.busy = messy;
      half = null;
    });
  }

  Widget choices(Iterable<String> all, String? value, ValueChanged<String> pick) => Wrap(
    spacing: 8, runSpacing: 4,
    children: [for (final c in all) ChoiceChip(label: Text(c), selected: c == value, onSelected: (_) => pick(c))]);

  @override
  Widget build(BuildContext context) {
    final a = dress == null || place == null
        ? null
        : advise(dress!, place!, busy: busy, selfie: widget.selfie, half: half);
    const title = TextStyle(fontSize: 18, fontWeight: FontWeight.w600);
    return Scaffold(
      appBar: AppBar(title: const Text('আমাকে কোন পোজ মানাবে')),
      body: ListView(padding: const EdgeInsets.all(16), children: [
        const Text('কী পরেছেন?', style: title),
        choices(dresses.keys, dress, (v) => setState(() {
          dress = v;
          half = null;
        })),
        const SizedBox(height: 16),
        const Text('কোথায় তুলবেন?', style: title),
        choices(places.keys, place, (v) => setState(() {
          place = v;
          half = null;
        })),
        const SizedBox(height: 8),
        OutlinedButton(onPressed: checking ? null : checkPlace,
            child: Text(checking ? 'দেখা হচ্ছে…' : 'জায়গাটার ছবি তুলে দেখান (ইচ্ছা হলে)')),
        if (note != null) Text(note!),
        if (a != null) ...[
          const SizedBox(height: 16),
          Text(a.half ? 'হাফ (কোমর পর্যন্ত)' : 'ফুল (পুরো শরীর)', style: title),
          for (final w in a.why) Text('• $w'),
          const SizedBox(height: 8),
          SegmentedButton<bool>(
            segments: const [
              ButtonSegment(value: true, label: Text('হাফ')),
              ButtonSegment(value: false, label: Text('ফুল')),
            ],
            selected: {a.half},
            onSelectionChanged: (v) => setState(() => half = v.first)),
          GridView.count(crossAxisCount: 2, childAspectRatio: 3 / 4, shrinkWrap: true,
            physics: const NeverScrollableScrollPhysics(),
            children: [
              for (final pose in a.picks)
                Card(child: InkWell(
                  onTap: () => Navigator.push(context,
                      MaterialPageRoute(builder: (_) => CameraScreen(pose, selfie: widget.selfie))),
                  child: Padding(padding: const EdgeInsets.all(8), child: pose.figure()))),
            ]),
        ],
      ]),
    );
  }
}
