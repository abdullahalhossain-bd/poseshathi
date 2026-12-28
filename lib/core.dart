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
  Pose(this.id, this.asset, this.tag, {this.data});
  final Map<String, dynamic>? data; // নিজের ছবি থেকে বানানো পোজ
  factory Pose.custom(String json) {
    final d = jsonDecode(json) as Map<String, dynamic>;
    return Pose(0, '', '', data: d);
  }
  Map<String, Object> get startArgs => {
    'poseId': id,
    if (data != null) 'limbs': data!['limbs'] as Object,
    'strictness': Store.p.getDouble('strictness') ?? .5,
    'confidence': Store.flag('confidence', true),
  };
  final int id;
  final String asset, tag;
  String get name => data == null ? 'পোজ $id' : 'আমার পোজ';
  Widget figure({double opacity = 1}) => Opacity(opacity: opacity, child: data == null
      ? SvgPicture.asset(asset, semanticsLabel: name)
      : Center(child: AspectRatio(aspectRatio: (data!['aspect'] as num).toDouble(),
          child: CustomPaint(painter: Outline(data!['points'] as List)))));
}

const _files = ['komore-hat', 'matha-chhoa', 'hat-bhaj', 'khola-hat', 'chibuke-hat', 'soja', 'dui-hat-upore'];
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
    : const ColoredBox(color: elevated, child: Center(child: Text('ডেমো: ছবি নেই')));
