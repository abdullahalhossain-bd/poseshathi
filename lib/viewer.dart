import 'dart:io';
import 'dart:math';
import 'package:flutter/material.dart';
import 'package:share_plus/share_plus.dart';
import 'core.dart';

/// লাইব্রেরির ছবি বড় করে দেখা: পাশে সোয়াইপ, দুই আঙুলে জুম, শেয়ার আর মোছা।
class PhotoViewer extends StatefulWidget {
  const PhotoViewer(this.start, {super.key});
  final int start;
  @override
  State<PhotoViewer> createState() => _ViewerState();
}

class _ViewerState extends State<PhotoViewer> {
  late final List<String> photos = List.of(Store.list('photos'));
  late int index = widget.start;
  late final PageController pages = PageController(initialPage: widget.start);
  final zoom = TransformationController();
  bool zoomed = false; // জুম করা অবস্থায় সোয়াইপ বন্ধ, যাতে ছবি সরানো যায়

  @override
  void dispose() {
    pages.dispose();
    zoom.dispose();
    super.dispose();
  }

  Future<void> share() async {
    final path = photos[index];
    if (!File(path).existsSync()) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('ছবিটা আর পাওয়া যাচ্ছে না')));
      return;
    }
    await Share.shareXFiles([XFile(path)]);
  }

  Future<void> remove() async {
    final ok = await showDialog<bool>(context: context, builder: (c) => AlertDialog(
      title: const Text('ছবিটা মুছবেন?'),
      content: const Text('অ্যাপ আর ফোনের গ্যালারি, দুই জায়গা থেকেই মুছবে। আর ফেরত আনা যাবে না।'),
      actions: [
        TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('থাক')),
        TextButton(onPressed: () => Navigator.pop(c, true), child: const Text('মুছুন')),
      ]));
    if (ok != true || !mounted) return;
    final messenger = ScaffoldMessenger.of(context);
    final path = photos.removeAt(index);
    await Store.p.setStringList('photos', photos);
    // অ্যাপের ফাইল মোছার আগে, কারণ ওটার সাথে মিলিয়েই গ্যালারির কপি খোঁজা হয়।
    var removed = 0;
    try {
      removed = await Engine().deleteFromGallery(path);
    } catch (_) {
      // নিচের বার্তাই দেখানো হবে।
    }
    messenger.showSnackBar(SnackBar(content: Text(removed > 0
        ? 'অ্যাপ আর গ্যালারি থেকে মুছেছে'
        : 'অ্যাপ থেকে মুছেছে। গ্যালারিতে থাকলে সেখান থেকে নিজে মুছুন।')));
    try {
      if (File(path).existsSync()) await File(path).delete();
    } on FileSystemException {
      // তালিকা থেকে সরানো হয়ে গেছে; ফাইলটা থেকে গেলে ক্ষতি নেই।
    }
    if (!mounted) return;
    if (photos.isEmpty) {
      Navigator.pop(context);
      return;
    }
    zoom.value = Matrix4.identity();
    setState(() {
      zoomed = false;
      index = min(index, photos.length - 1);
    });
    pages.jumpToPage(index);
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(
      title: Text(photos.isEmpty ? '' : '${index + 1} / ${photos.length}'),
      actions: [
        IconButton(tooltip: 'শেয়ার', onPressed: photos.isEmpty ? null : share, icon: const Icon(Icons.share)),
        IconButton(tooltip: 'ছবি মুছুন', onPressed: photos.isEmpty ? null : remove, icon: const Icon(Icons.delete_outline)),
      ]),
    body: PageView.builder(
      controller: pages,
      physics: zoomed ? const NeverScrollableScrollPhysics() : null,
      itemCount: photos.length,
      onPageChanged: (i) {
        zoom.value = Matrix4.identity();
        setState(() {
          index = i;
          zoomed = false;
        });
      },
      itemBuilder: (_, i) => InteractiveViewer(
        transformationController: i == index ? zoom : null,
        maxScale: 4,
        onInteractionEnd: (_) => setState(() => zoomed = zoom.value.getMaxScaleOnAxis() > 1.05),
        child: File(photos[i]).existsSync()
            ? Image.file(File(photos[i]), fit: BoxFit.contain)
            : const Center(child: Text('ছবিটা আর পাওয়া যাচ্ছে না')),
      )),
  );
}
