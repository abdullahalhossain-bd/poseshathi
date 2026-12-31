import 'dart:math';

/// তোলা ছবির শরীরের ৩৩টা পয়েন্ট দেখে চোখে পড়ার মতো ভুলগুলো। খালি তালিকা মানে এই
/// পরীক্ষাগুলোতে কিছু ধরা পড়েনি; ছবি সুন্দর হয়েছে কিনা তার বিচার এটা নয়।
/// [points]-এ না দেখা অংশ null, বাকিগুলো 0..1 মাপের [x, y]। সীমাগুলো আন্দাজে বসানো।
List<String> photoProblems(
  List points,
  double aspect, {
  bool halfBody = false,
  bool lowAngle = false,
  bool selfie = false,
}) {
  List<num>? at(int i) => (points[i] as List?)?.cast<num>();
  final found = <String>[];
  final nose = at(0);
  final hasShoulders = at(11) != null && at(12) != null;
  if (nose == null) {
    return hasShoulders ? const [] : ['মুখ পরিষ্কার দেখা যাচ্ছে না'];
  }
  final maxNose = (lowAngle || selfie) ? .55 : .4;
  if (nose[1] < .07) found.add('মাথার ওপরে জায়গা খুব কম');
  if (nose[1] > maxNose) found.add('ওপরে ফাঁকা বেশি');
  if ((nose[0] - .5).abs() > .22) found.add('মানুষটা একপাশে চলে গেছে');
  if (!halfBody && !selfie && [27, 28].any((i) => at(i) == null || at(i)![1] > .98)) {
    found.add(lowAngle ? 'পা বা বাইকের নিচের অংশ কেটে গেছে' : 'পা কাটা গেছে বা দেখা যাচ্ছে না');
  }
  if (!selfie && [15, 16].any((i) => at(i) == null)) found.add('একটা হাত দেখা যাচ্ছে না');
  // দুই বিন্দুর রেখা আনুভূমিক থেকে কত ডিগ্রি।
  double angle(List<num> a, List<num> b) =>
      atan2((b[1] - a[1]).abs(), (b[0] - a[0]).abs() * aspect) * 180 / pi;
  final le = at(7), re = at(8);
  if (le != null && re != null && angle(le, re) > 20) found.add('মাথা অনেকটা কাত');
  final s1 = at(11), s2 = at(12), h1 = at(23), h2 = at(24);
  if (s1 != null && s2 != null && h1 != null && h2 != null) {
    final top = [(s1[0] + s2[0]) / 2, (s1[1] + s2[1]) / 2];
    final bottom = [(h1[0] + h2[0]) / 2, (h1[1] + h2[1]) / 2];
    if (angle(bottom, top) < 76) found.add('শরীর একদিকে হেলে আছে');
  }
  return found;
}
