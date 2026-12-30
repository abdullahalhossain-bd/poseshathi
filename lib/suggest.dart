import 'dart:convert';
import 'core.dart';

/// পোস্ট করার জন্য কোন ছবিটা ভালো, আর কেন।
Future<({int index, String why})> suggestBest(Engine engine, List<String> paths) async {
  final all = (jsonDecode(await engine.suggest(paths)) as List).cast<Map<String, dynamic>>();
  var best = 0;
  for (var i = 1; i < all.length; i++) {
    if ((all[i]['score'] as int) > (all[best]['score'] as int)) best = i;
  }
  final why = [
    for (final g in all[best]['good'] as List) '✓ $g',
    for (final b in all[best]['bad'] as List) '• $b',
  ].join('\n');
  return (index: best, why: why);
}
