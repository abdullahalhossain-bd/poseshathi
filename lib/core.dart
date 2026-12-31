import 'dart:convert';
import 'dart:io';
import 'package:flutter/material.dart';
import 'package:flutter_svg/flutter_svg.dart';
import 'package:shared_preferences/shared_preferences.dart';
export 'engine.dart';
import 'engine.dart';

const bg = Color(0xFF0E0F12), surface = Color(0xFF1A1C20), elevated = Color(0xFF24262B);
const accent = Color(0xFFFF6A3D), success = Color(0xFF3DDC97), warning = Color(0xFFFFC24B);
const ink = Color(0xFFF5F5F7), muted = Color(0xFFA0A3AB);

final theme = ThemeData(
  brightness: Brightness.dark,
  scaffoldBackgroundColor: bg,
  colorScheme: const ColorScheme.dark(primary: accent, onPrimary: bg, surface: surface, onSurface: ink),
  filledButtonTheme: FilledButtonThemeData(style: FilledButton.styleFrom(
    minimumSize: const Size(48, 56),
    shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)))),
);

class Pose {
  Pose(this.id, this.asset, this.tag, {this.data, this.half = false});
  /// কোমর পর্যন্ত: শুধু হাতের ভঙ্গি মেলানো হয়।
  final bool half;
  Pose get asHalf => Pose(id, asset, tag, half: true);
  final Map<String, dynamic>? data; // নিজের ছবি থেকে বানানো পোজ
  factory Pose.custom(String json) {
    final d = jsonDecode(json) as Map<String, dynamic>;
    return Pose(0, '', '', data: d);
  }
  /// হাত-পায়ের কোণ নেই এমন পোজ: কোচিং ছাড়া শুধু ছবিটা দেখানো হয়।
  bool get guideOnly => data != null && (data!['limbs'] as List).isEmpty;
  Map<String, Object> get startArgs => {
    'poseId': id,
    'half': half,
    'guideOnly': guideOnly,
    if (data != null) 'limbs': data!['limbs'] as Object,
    if (data?['headArm'] != null) 'headArm': data!['headArm'] as Object,
    'strictness': Store.p.getDouble('strictness') ?? .5,
    'confidence': Store.flag('confidence', true),
    'autoCapture': Store.flag('autoCapture', true),
  };
  final int id;
  final String asset, tag;
  String get name => data == null ? '${_poseLabels[(id - 1) % _poseLabels.length]} $id' : 'আমার পোজ';
  /// রেফারেন্স ছবির মাপ, কোমরের মাঝখান আর কাঁধ থেকে কোমরের দূরত্ব।
  ({Size size, Offset hips, double torso})? get reference {
    // অ্যাপের SVG গুলোর viewBox 200x440, কাঁধ y=105, কোমর y=232।
    if (data == null) return (size: Size(200, half ? 250 : 440), hips: const Offset(100, 232), torso: 127.0);
    final points = data!['points'] as List;
    if ([11, 12, 23, 24].any((i) => points[i] == null)) return null;
    final size = Size(((data!['aspect'] as num) * 1000).toDouble(), 1000);
    Offset at(int i) => Offset((points[i][0] as num) * size.width, (points[i][1] as num) * size.height);
    final hips = (at(23) + at(24)) / 2;
    final torso = ((at(11) + at(12)) / 2 - hips).distance;
    return torso > 0 ? (size: size, hips: hips, torso: torso) : null;
  }

  Widget figure({double opacity = 1}) {
    final rawAspect = (data?['aspect'] as num?)?.toDouble();
    final safeAspect = (rawAspect != null && rawAspect.isFinite && rawAspect > 0) ? rawAspect : 0.75;
    return Opacity(opacity: opacity, child: data == null
        ? (half ? _upper() : SvgPicture.asset(asset, semanticsLabel: name))
        : Center(child: AspectRatio(aspectRatio: safeAspect, child: _custom())));
  }

  /// পুরো পোজের ওপরের অংশটুকু।
  Widget _upper() => Center(child: AspectRatio(aspectRatio: 200 / 250, child: FittedBox(
      fit: BoxFit.cover, alignment: Alignment.topCenter, clipBehavior: Clip.hardEdge,
      child: SizedBox(width: 200, height: 440, child: SvgPicture.asset(asset, semanticsLabel: name)))));

  /// আসল ছবি থাকলে সেটাই, না থাকলে (আগে সেভ করা পোজ) পয়েন্টের রেখা।
  Widget _custom() {
    final path = data!['image'] as String?;
    if (path != null && File(path).existsSync()) {
      return Image.file(
        File(path),
        fit: BoxFit.cover,
        semanticLabel: name,
        errorBuilder: (_, __, ___) => const Center(child: Icon(Icons.accessibility_new, color: muted, size: 40)),
      );
    }
    final points = data!['points'] as List?;
    final hasAnyPoint = points != null && points.any((p) => p != null);
    if (!hasAnyPoint) {
      return const Center(child: Icon(Icons.accessibility_new, color: muted, size: 40));
    }
    return CustomPaint(painter: Outline(points));
  }
}

/// [body]-র কাঁধ-কোমর দেখে রেফারেন্সটা ক্যামেরার ছবির কোথায় ও কত বড় বসবে।
/// মানুষ পাওয়া না গেলে বা রেফারেন্সে কাঁধ-কোমর না থাকলে null।
Rect? ghostRect(Pose pose, List<Offset> body, Size frame, bool mirror) {
  final ref = pose.reference;
  if (ref == null || body.length != 33) return null;
  Offset at(int i) => Offset((mirror ? 1 - body[i].dx : body[i].dx) * frame.width, body[i].dy * frame.height);
  final hips = (at(23) + at(24)) / 2;
  final torso = ((at(11) + at(12)) / 2 - hips).distance;
  if (torso < frame.height * .08) return null;
  final scale = torso / ref.torso;
  return (hips - ref.hips * scale) & (ref.size * scale);
}

/// নিজের ছবি থেকে বানানো পোজের ক্যামেরা-ফ্রেম: ছবির মানুষটার রেখা, রেখা না থাকলে হালকা ছবি।
/// অন্য পোজে null।
Widget? photoFrame(Pose pose) {
  bool there(String? path) => path != null && File(path).existsSync();
  final line = pose.data?['outline'] as String?;
  final photo = pose.data?['image'] as String?;
  // Use BoxFit.contain so square (1:1) or non-4:3 reference photos never zoom/crop on the 4:3 camera preview.
  if (there(line)) return Opacity(opacity: .85, child: Image.file(File(line!), fit: BoxFit.contain));
  if (there(photo)) return Opacity(opacity: .3, child: Image.file(File(photo!), fit: BoxFit.contain));
  return null;
}

Future<void> deletePoseImage(String json) async {
  final data = jsonDecode(json) as Map<String, dynamic>;
  for (final path in [data['image'] as String?, data['outline'] as String?]) {
    if (path != null && File(path).existsSync()) await File(path).delete();
  }
}

const _files = ['komore-hat', 'matha-chhoa', 'hat-bhaj', 'khola-hat', 'chibuke-hat', 'soja', 'dui-hat-upore'];
const _poseLabels = ['কোমরে হাত', 'মাথা ছোঁয়া', 'হাত ভাঁজ', 'খোলা হাত', 'চিবুকে হাত', 'সোজা দাঁড়ানো', 'দুই হাত উপরে'];
const tags = ['ঈদ', 'বৈশাখ', 'বিয়ে'];
// খসড়া পোজ ও ট্যাগ; আসল লাইব্রেরি এলে বদলাবে।
final poses = List.generate(20, (i) => Pose(i + 1,
    'assets/poses/${'${i + 1}'.padLeft(2, '0')}_${_files[i % 7]}.svg', tags[i % 3]));

const samples = [
  PoseUiState(state: 'searching', hintText: 'পুরো শরীর ফ্রেমে আনুন'),
  PoseUiState(state: 'aligning', hintText: 'বাঁ হাতটা কোমরে রাখুন', scorePercent: 62),
  PoseUiState(state: 'holding', hintText: 'দারুণ! এভাবেই থাকুন', scorePercent: 91),
  PoseUiState(state: 'capturing', hintText: 'ছবি উঠছে…', scorePercent: 91),
];

class Outline extends CustomPainter {
  Outline(this.points);
  final List points; // ৩৩টি [x,y] বা null
  static const bones = [[11, 12], [11, 13], [13, 15], [12, 14], [14, 16], [11, 23], [12, 24],
    [23, 24], [23, 25], [25, 27], [24, 26], [26, 28]];
  @override
  void paint(Canvas canvas, Size s) {
    final paint = Paint()..color = ink..strokeWidth = s.width * .04..strokeCap = StrokeCap.round;
    Offset? at(int i) => points[i] == null ? null
        : Offset((points[i][0] as num) * s.width, (points[i][1] as num) * s.height);
    for (final b in bones) {
      final a = at(b[0]), c = at(b[1]);
      if (a != null && c != null) canvas.drawLine(a, c, paint);
    }
    final head = at(0);
    if (head != null) canvas.drawCircle(head, s.width * .07, paint);
  }
  @override
  bool shouldRepaint(Outline old) => old.points != points;
}

class Store {
  static late SharedPreferences p;
  static bool flag(String k, [bool d = false]) => p.getBool(k) ?? d;
  static List<String> list(String k) => p.getStringList(k) ?? [];
  static Future<void> add(String k, List<String> v) => p.setStringList(k, [...v, ...list(k)]);
}

Widget photo(String? path) => path != null && File(path).existsSync()
    ? Image.file(File(path), fit: BoxFit.cover)
    : const ColoredBox(color: elevated, child: Center(child: Text('ছবি নেই')));
