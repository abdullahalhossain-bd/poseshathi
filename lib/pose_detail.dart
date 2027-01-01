import 'dart:io';
import 'package:flutter/material.dart';
import 'package:share_plus/share_plus.dart';
import 'camera.dart';
import 'core.dart';

/// প্রফেশনাল ফুল-স্ক্রিন পোজ ডিটেইল ভিউয়ার: ব্যাক, ইনফো, বুকমার্ক, শেয়ার, লাইক ও "Try Pose" বোতাম।
class PoseDetailScreen extends StatefulWidget {
  const PoseDetailScreen(this.pose, {super.key, this.selfie = false, this.storageKey});
  final Pose pose;
  final bool selfie;
  /// কাস্টম পোজের জন্য তার JSON স্ট্রিং বা বিল্ট-ইন পোজের জন্য unique আইডি।
  final String? storageKey;

  @override
  State<PoseDetailScreen> createState() => _PoseDetailScreenState();
}

class _PoseDetailScreenState extends State<PoseDetailScreen> {
  String get _favKey => widget.storageKey ?? 'pose_${widget.pose.id}';
  bool get _saved => Store.list('favoritePoses').contains(_favKey);
  bool get _liked => Store.flag('liked_$_favKey');
  int get _likes => Store.p.getInt('likes_$_favKey') ?? (widget.pose.id == 0 ? 1 : 5 + (widget.pose.id % 12));

  Future<void> _toggleSave() async {
    final list = List<String>.of(Store.list('favoritePoses'));
    if (list.contains(_favKey)) {
      list.remove(_favKey);
    } else {
      list.insert(0, _favKey);
    }
    await Store.p.setStringList('favoritePoses', list);
    if (mounted) {
      setState(() {});
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          behavior: SnackBarBehavior.floating,
          duration: const Duration(seconds: 1),
          content: Text(list.contains(_favKey) ? 'পছন্দের তালিকায় সেভ হয়েছে' : 'পছন্দের তালিকা থেকে সরানো হয়েছে'),
        ),
      );
    }
  }

  Future<void> _toggleLike() async {
    final next = !_liked;
    await Store.p.setBool('liked_$_favKey', next);
    await Store.p.setInt('likes_$_favKey', next ? _likes + 1 : (_likes - 1).clamp(0, 99999));
    if (mounted) setState(() {});
  }

  Future<void> _share() async {
    final imgPath = widget.pose.data?['image'] as String?;
    if (imgPath != null && File(imgPath).existsSync()) {
      await Share.shareXFiles([XFile(imgPath)], text: 'PoseSathi: ${widget.pose.name}');
      return;
    }
    await Share.share('PoseSathi অ্যাপে এই পোজটি দেখুন: ${widget.pose.name}');
  }

  void _showInfo() {
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: surface,
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(20))),
      builder: (c) => SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(20, 16, 20, 24),
          child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(widget.pose.name, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.bold)),
            const SizedBox(height: 8),
            Text(
              widget.pose.data != null
                  ? (widget.pose.guideOnly
                      ? 'কাস্টম গাইড পোজ — আউটলাইনের সাথে মিলিয়ে নিজে শাটার চাপুন।'
                      : 'কাস্টম AI পোজ — হাত-পা ও মাথার অবস্থান মিলিয়ে অটো-ক্যাপচার করা যাবে।')
                  : 'ক্যাটাগরি: ${widget.pose.tag.isEmpty ? "সাধারণ" : widget.pose.tag} · বিল্ট-ইন পোজ',
              style: const TextStyle(color: muted),
            ),
            const SizedBox(height: 12),
            const Text(
              'টিপস: ক্যামেরা স্ক্রিনের ডান পাশের ফ্লিপ আইকন দিয়ে আউটলাইন উল্টাতে পারেন এবং বাইক/লো-অ্যাঙ্গেল ছবির জন্য ড্রপডাউন থেকে বাইক মোড চালু করুন।',
              style: TextStyle(fontSize: 13, color: Colors.white70),
            ),
          ]),
        ),
      ),
    );
  }

  Widget _roundBtn({required IconData icon, required String tooltip, required VoidCallback onTap, Color? color}) {
    return Container(
      decoration: BoxDecoration(color: Colors.black.withOpacity(.46), shape: BoxShape.circle),
      child: IconButton(
        tooltip: tooltip,
        color: color ?? Colors.white,
        onPressed: onTap,
        icon: Icon(icon, size: 22),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final imgPath = widget.pose.data?['image'] as String?;
    final hasPhoto = imgPath != null && File(imgPath).existsSync();
    return Scaffold(
      backgroundColor: Colors.black,
      body: Stack(fit: StackFit.expand, children: [
        // Full-screen hero photo or styled silhouette card
        hasPhoto
            ? Image.file(File(imgPath), fit: BoxFit.cover)
            : Container(
                decoration: const BoxDecoration(
                  gradient: LinearGradient(
                    begin: Alignment.topLeft,
                    end: Alignment.bottomRight,
                    colors: [Color(0xFF1C1F26), Color(0xFF0D0E12)],
                  ),
                ),
                padding: const EdgeInsets.symmetric(horizontal: 40, vertical: 100),
                child: widget.pose.figure(),
              ),

        // Subtle readability gradients
        const Positioned(
          left: 0,
          right: 0,
          top: 0,
          height: 120,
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
          height: 180,
          child: IgnorePointer(
            child: DecoratedBox(
              decoration: BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.bottomCenter,
                  end: Alignment.topCenter,
                  colors: [Color(0xCC000000), Colors.transparent],
                ),
              ),
            ),
          ),
        ),

        // Top floating bar
        SafeArea(
          child: Stack(children: [
            Positioned(
              left: 14,
              top: 10,
              child: _roundBtn(
                icon: Icons.chevron_left,
                tooltip: 'ফিরে যান',
                onTap: () => Navigator.maybePop(context),
              ),
            ),
            Positioned(
              right: 14,
              top: 10,
              child: Row(children: [
                _roundBtn(icon: Icons.info_outline, tooltip: 'পোজের তথ্য', onTap: _showInfo),
                const SizedBox(width: 8),
                _roundBtn(
                  icon: _saved ? Icons.bookmark : Icons.bookmark_border,
                  tooltip: 'সেভ করুন',
                  color: _saved ? accent : Colors.white,
                  onTap: _toggleSave,
                ),
                const SizedBox(width: 8),
                _roundBtn(icon: Icons.ios_share, tooltip: 'শেয়ার', onTap: _share),
              ]),
            ),

            // Bottom-left pose name pill (matching reference aesthetic)
            Positioned(
              left: 16,
              bottom: 34,
              child: Container(
                padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
                decoration: BoxDecoration(
                  color: Colors.black.withOpacity(.55),
                  borderRadius: BorderRadius.circular(24),
                  border: Border.all(color: Colors.white.withOpacity(.16)),
                ),
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      widget.pose.name,
                      style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600, color: Colors.white),
                    ),
                    if (widget.pose.tag.isNotEmpty)
                      Text(widget.pose.tag, style: const TextStyle(fontSize: 11, color: Colors.white70)),
                  ],
                ),
              ),
            ),

            // Bottom-right like counter + floating "Try this pose" camera button
            Positioned(
              right: 16,
              bottom: 24,
              child: Column(mainAxisSize: MainAxisSize.min, children: [
                _roundBtn(
                  icon: _liked ? Icons.favorite : Icons.favorite_border,
                  tooltip: 'পছন্দ',
                  color: _liked ? const Color(0xFFFF4D6D) : Colors.white,
                  onTap: _toggleLike,
                ),
                const SizedBox(height: 2),
                Text('$_likes', style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600, color: Colors.white)),
                const SizedBox(height: 12),
                GestureDetector(
                  onTap: () => Navigator.push(
                    context,
                    MaterialPageRoute(builder: (_) => CameraScreen(widget.pose, selfie: widget.selfie)),
                  ),
                  child: Container(
                    width: 56,
                    height: 56,
                    decoration: BoxDecoration(
                      gradient: const LinearGradient(colors: [accent, Color(0xFFFF914D)]),
                      shape: BoxShape.circle,
                      boxShadow: [BoxShadow(color: accent.withOpacity(.45), blurRadius: 12, offset: const Offset(0, 4))],
                    ),
                    child: const Icon(Icons.center_focus_strong, color: Colors.black, size: 28),
                  ),
                ),
              ]),
            ),
          ]),
        ),
      ]),
    );
  }
}
