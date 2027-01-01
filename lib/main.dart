import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:image_picker/image_picker.dart';
import 'package:path_provider/path_provider.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'advisor.dart';
import 'camera.dart';
import 'pose_detail.dart';
import 'core.dart';
import 'suggest.dart';
import 'viewer.dart';
import 'models/model_manager.dart';
import 'models/model_manager_screen.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  Store.p = await SharedPreferences.getInstance();
  runApp(MaterialApp(
    title: 'PoseSathi',
    debugShowCheckedModeBanner: false,
    theme: theme,
    home: const Shell(),
  ));
  // Run optional model manager restoration after first frame so startup never blocks on a white screen.
  unawaited(OfflineModelManager.instance.initialize().catchError((Object e) {
    debugPrint('Offline model manager unavailable: $e');
  }));
}

void open(BuildContext c, Widget w) => Navigator.push(c, MaterialPageRoute(builder: (_) => w));

class Shell extends StatefulWidget {
  const Shell({super.key});
  @override
  State<Shell> createState() => _ShellState();
}

class _ShellState extends State<Shell> {
  int tab = 0;
  @override
  Widget build(BuildContext context) => Scaffold(
    body: SafeArea(child: [const Home(), const Library(), const Settings()][tab]),
    floatingActionButton: FloatingActionButton.large(
      tooltip: 'ক্যামেরা', onPressed: () => open(context, const Picker()),
      child: const Icon(Icons.camera_alt)),
    bottomNavigationBar: NavigationBar(
      selectedIndex: tab, onDestinationSelected: (i) => setState(() => tab = i),
      destinations: const [
        NavigationDestination(icon: Icon(Icons.home_outlined), label: 'হোম'),
        NavigationDestination(icon: Icon(Icons.grid_view), label: 'লাইব্রেরি'),
        NavigationDestination(icon: Icon(Icons.settings_outlined), label: 'সেটিংস'),
      ]),
  );
}

class Home extends StatelessWidget {
  const Home({super.key});
  Widget card(BuildContext c, String title, bool solo) => Card(
    color: solo ? elevated : accent,
    child: InkWell(onTap: () => open(c, Picker(selfie: solo)), child: SizedBox(height: 160, child: Center(
      child: Text(title, style: TextStyle(fontSize: 22, fontWeight: FontWeight.bold, color: solo ? ink : bg))))));
  @override
  Widget build(BuildContext context) => ListView(padding: const EdgeInsets.all(16), children: [
    const Text('আজ কে ছবি তুলবে?', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w600)),
    card(context, 'অন্য কেউ তুলবে', false),
    card(context, 'আমি একা', true),
    const SizedBox(height: 16),
    Card(
      color: surface,
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: const [
            Text('দ্রুত টিপস', style: TextStyle(fontSize: 16, fontWeight: FontWeight.bold)),
            SizedBox(height: 8),
            Text('• বাইক বা লো-অ্যাঙ্গেল ছবির জন্য ক্যামেরা স্ক্রিনের বাইক আইকন চালু করুন।', style: TextStyle(color: muted)),
            SizedBox(height: 4),
            Text('• নিজের পছন্দের ছবি থেকে পোজ বানাতে লাইব্রেরি ট্যাবে যান।', style: TextStyle(color: muted)),
            SizedBox(height: 4),
            Text('• হাত-আঙুল ও ব্যাকগ্রাউন্ডের বাড়তি গাইডের জন্য সেটিংস থেকে অফলাইন মডেল নামিয়ে নিন।', style: TextStyle(color: muted)),
          ],
        ),
      ),
    ),
  ]);
}

class Picker extends StatefulWidget {
  const Picker({super.key, this.selfie = false});
  final bool selfie;
  @override
  State<Picker> createState() => _PickerState();
}

class _PickerState extends State<Picker> {
  static const _tabs = ['সব', 'আমার', 'পছন্দ', ...tags];

  Widget _poseCard(BuildContext context, Pose p, String favKey) {
    final isFav = Store.list('favoritePoses').contains(favKey);
    final isCustomPhoto = p.data?['image'] is String && File(p.data!['image'] as String).existsSync();
    return ClipRRect(
      borderRadius: BorderRadius.circular(18),
      child: Material(
        color: surface,
        child: InkWell(
          onTap: () async {
            await Navigator.push(
              context,
              MaterialPageRoute(builder: (_) => PoseDetailScreen(p, selfie: widget.selfie, storageKey: favKey)),
            );
            if (mounted) setState(() {});
          },
          child: Stack(fit: StackFit.expand, children: [
            isCustomPhoto
                ? Image.file(File(p.data!['image'] as String), fit: BoxFit.cover)
                : Container(
                    decoration: const BoxDecoration(
                      gradient: LinearGradient(
                        begin: Alignment.topLeft,
                        end: Alignment.bottomRight,
                        colors: [Color(0xFF22252D), Color(0xFF14161B)],
                      ),
                    ),
                    padding: const EdgeInsets.fromLTRB(18, 16, 18, 42),
                    child: p.figure(),
                  ),
            const Positioned(
              left: 0,
              right: 0,
              bottom: 0,
              height: 68,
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
            if (isFav)
              const Positioned(
                top: 8,
                right: 8,
                child: CircleAvatar(
                  radius: 13,
                  backgroundColor: Color(0x99000000),
                  child: Icon(Icons.bookmark, size: 15, color: accent),
                ),
              ),
            Positioned(
              left: 10,
              right: 44,
              bottom: 10,
              child: Text(
                p.name,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w600, color: Colors.white),
              ),
            ),
            Positioned(
              right: 6,
              bottom: 6,
              child: InkWell(
                onTap: () => open(context, CameraScreen(p, selfie: widget.selfie)),
                customBorder: const CircleBorder(),
                child: Container(
                  width: 32,
                  height: 32,
                  decoration: BoxDecoration(
                    color: accent.withOpacity(.92),
                    shape: BoxShape.circle,
                  ),
                  child: const Icon(Icons.camera_alt, size: 16, color: bg),
                ),
              ),
            ),
          ]),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final customRaw = Store.list('customPoses');
    final favs = Store.list('favoritePoses');
    return DefaultTabController(
      length: _tabs.length,
      child: Scaffold(
        appBar: AppBar(
          title: const Text('পোজ বাছুন'),
          actions: [
            if (Store.flag('suggest', true))
              TextButton(
                onPressed: () => open(context, AdvisorScreen(selfie: widget.selfie)),
                child: const Text('✨ কোনটা মানাবে?'),
              ),
          ],
          bottom: TabBar(isScrollable: true, tabs: [for (final t in _tabs) Tab(text: t)]),
        ),
        body: TabBarView(children: [
          for (final t in _tabs)
            Builder(builder: (context) {
              final items = <(Pose, String)>[
                if (t == 'সব' || t == 'আমার' || t == 'পছন্দ')
                  for (final raw in customRaw)
                    if (t != 'পছন্দ' || favs.contains(raw)) (Pose.custom(raw), raw),
                for (final p in poses)
                  if (t == 'সব' || p.tag == t || (t == 'পছন্দ' && favs.contains('pose_${p.id}')))
                    (p, 'pose_${p.id}'),
              ];
              if (items.isEmpty) {
                return Center(
                  child: Text(
                    t == 'পছন্দ'
                        ? 'এখনো কোনো পোজ সেভ করা হয়নি।\nযেকোনো পোজে ট্যাপ করে বুকমার্ক করুন।'
                        : 'এই ক্যাটাগরিতে এখনো কোনো পোজ নেই।',
                    textAlign: TextAlign.center,
                    style: const TextStyle(color: muted),
                  ),
                );
              }
              return GridView.builder(
                padding: const EdgeInsets.all(14),
                gridDelegate: const SliverGridDelegateWithFixedCrossAxisCount(
                  crossAxisCount: 2,
                  childAspectRatio: 0.72,
                  crossAxisSpacing: 12,
                  mainAxisSpacing: 12,
                ),
                itemCount: items.length,
                itemBuilder: (_, idx) => _poseCard(context, items[idx].$1, items[idx].$2),
              );
            }),
        ]),
      ),
    );
  }
}

class Library extends StatefulWidget {
  const Library({super.key});
  @override
  State<Library> createState() => _LibraryState();
}

class _LibraryState extends State<Library> {
  bool busy = false;
  bool picking = false;

  /// শেষের ১২টা ছবির মধ্যে থেকে একটা বেছে দেখায়।
  Future<void> pickForPost(List<String> photos) async {
    setState(() => picking = true);
    final recent = photos.length > 12 ? photos.sublist(photos.length - 12) : photos;
    try {
      final best = await suggestBest(Engine(), recent);
      if (!mounted) return;
      await showDialog<void>(context: context, builder: (c) => AlertDialog(
        title: const Text('পোস্টের জন্য পরামর্শ'),
        content: SingleChildScrollView(child: Column(mainAxisSize: MainAxisSize.min, children: [
          SizedBox(width: double.maxFinite, height: 280, child: photo(recent[best.index])),
          const SizedBox(height: 8),
          Text(best.why),
        ])),
        actions: [TextButton(onPressed: () => Navigator.pop(c), child: const Text('ঠিক আছে'))]));
    } catch (_) {
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('ছবিগুলো যাচাই করা যায়নি')));
    } finally {
      if (mounted) setState(() => picking = false);
    }
  }

  Future<void> upload() async {
    final x = await ImagePicker().pickImage(source: ImageSource.gallery);
    if (x == null || !mounted) return;
    setState(() => busy = true);
    var msg = 'পোজ সেভ হয়েছে';
    try {
      Map<String, dynamic>? data;
      try {
        data = jsonDecode(await Engine().extractPose(x.path)) as Map<String, dynamic>;
      } on PlatformException catch (e) {
        if (e.code != 'NO_POSE') rethrow;
      }
      // আসল ছবিটাই গাইড হিসেবে দেখানো হয়, তাই অ্যাপের নিজের ফোল্ডারে একটা কপি।
      final dir = await getApplicationDocumentsDirectory();
      final kept = await File(x.path).copy('${dir.path}/pose_${DateTime.now().microsecondsSinceEpoch}.jpg');
      if (data == null) {
        // হাত-পা যথেষ্ট দেখা যায়নি (যেমন অর্ধেক শরীরের ছবি): স্কোর ছাড়া, শুধু দেখে মেলানোর পোজ।
        final image = await decodeImageFromList(await kept.readAsBytes());
        data = {'aspect': image.width / image.height, 'limbs': [], 'points': List.filled(33, null)};
        image.dispose();
        msg = 'পোজ সেভ হয়েছে। এটায় স্কোর হবে না, ছবি দেখে মিলিয়ে বোতাম চাপুন।';
      } else if ((data['limbs'] as List).length < 8) {
        // ৮টা হাত-পায়ের অংশের মধ্যে কিছু ধরা না পড়লে স্কোর ভরসাযোগ্য নয়।
        msg = 'পোজ সেভ হয়েছে। হাত-পা পুরো ধরা যায়নি, তাই স্কোর ভুল হতে পারে। ছবি দেখে মিলিয়ে বোতাম চাপুন।';
      }
      data['image'] = kept.path;
      try {
        final out = '${kept.path}.outline.png';
        if (await Engine().outline(kept.path, out)) data['outline'] = out;
      } catch (_) {
        // রেখা না বানানো গেলে ক্যামেরায় ছবিটাই হালকা করে দেখানো হবে।
      }
      await Store.add('customPoses', [jsonEncode(data)]);
    } on FileSystemException {
      msg = 'ছবি সেভ করা যায়নি। ফোনে জায়গা আছে কিনা দেখুন।';
    } catch (_) {
      msg = 'ছবিটা পড়া যায়নি। আরেকটা ছবি দিন।';
    }
    if (!mounted) return;
    setState(() => busy = false);
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(behavior: SnackBarBehavior.floating, content: Text(msg)));
  }

  @override
  Widget build(BuildContext context) {
    final photos = Store.list('photos');
    final mine = Store.list('customPoses');
    return ListView(padding: const EdgeInsets.all(16), children: [
      FilledButton(onPressed: busy ? null : upload,
          child: Text(busy ? 'পোজ বের করা হচ্ছে…' : 'নিজের ছবি থেকে পোজ বানান')),
      const Text('ছবি আর পোজের পয়েন্ট শুধু আপনার ফোনেই থাকে।'),
      Wrap(spacing: 8, runSpacing: 8, children: [
        for (var i = 0; i < mine.length; i++)
          SizedBox(width: 104, height: 200, child: Column(children: [
            Expanded(child: InkWell(onTap: () => open(context, PoseDetailScreen(Pose.custom(mine[i]), storageKey: mine[i])),
                child: Card(child: Pose.custom(mine[i]).figure()))),
            IconButton(tooltip: 'পোজ মুছুন', icon: const Icon(Icons.delete_outline), onPressed: () async {
              await deletePoseImage(mine[i]);
              await Store.p.setStringList('customPoses', [...mine]..removeAt(i));
              if (mounted) setState(() {});
            }),
          ])),
      ]),
      const ListTile(title: Text('তোলা ছবি')),
      if (Store.flag('suggest', true) && photos.length > 1) OutlinedButton(
          onPressed: picking ? null : () => pickForPost(photos),
          child: Text(picking ? 'যাচাই হচ্ছে…' : '★ পোস্টের জন্য সেরা ছবি বাছুন')),
      if (photos.isEmpty) const Text('এখনো ছবি নেই। ক্যামেরা বোতাম চেপে প্রথম ছবি তুলুন।'),
      Wrap(spacing: 8, runSpacing: 8, children: [
        for (var i = 0; i < photos.length; i++)
          SizedBox(width: 104, height: 140, child: InkWell(
            onTap: () async {
              await Navigator.push(context, MaterialPageRoute(builder: (_) => PhotoViewer(i)));
              if (mounted) setState(() {});
            },
            child: photo(photos[i]))),
      ]),
    ]);
  }
}

class Settings extends StatefulWidget {
  const Settings({super.key});
  @override
  State<Settings> createState() => _SettingsState();
}

class _SettingsState extends State<Settings> {
  Widget toggle(String key, String title, [bool d = false]) => SwitchListTile(
    title: Text(title), value: Store.flag(key, d),
    onChanged: (v) async {
      await Store.p.setBool(key, v);
      if (mounted) setState(() {});
    });

  @override
  Widget build(BuildContext context) => ListView(children: [
    ListTile(
      leading: const Icon(Icons.downloading),
      title: const Text('অফলাইন মডেল ম্যানেজার'),
      subtitle: const Text('ঐচ্ছিক AI মডেল ডাউনলোড, আপডেট ও মুছুন'),
      trailing: const Icon(Icons.chevron_right),
      onTap: () => open(context, const ModelManagerScreen()),
    ),
    toggle('autoCapture', 'ভালো মুহূর্তে নিজে ছবি তুলবে', true),
    toggle('suggest', 'পোজ আর সেরা ছবির পরামর্শ', true),
    toggle('guide', 'কী করতে হবে তা অ্যানিমেশনে দেখাবে', true),
    toggle('voice', 'ভয়েস কোচিং', true),
    toggle('silent', 'নিঃশব্দ মোড'),
    toggle('confidence', 'আত্মবিশ্বাস মোড', true),
    const ListTile(title: Text('পোজ মেলানো কতটা কড়া'), subtitle: Text('বাঁয়ে সহজ, ডানে কড়া')),
    Slider(value: Store.p.getDouble('strictness') ?? .5, divisions: 10, onChanged: (v) async {
      await Store.p.setDouble('strictness', v);
      if (mounted) setState(() {});
    }),
    ListTile(title: const Text('আমার সব পোজ মুছুন'), onTap: () async {
      final ok = await showDialog<bool>(context: context, builder: (c) => AlertDialog(
        title: const Text('সব পোজ মুছবেন?'), actions: [
          TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('থাক')),
          TextButton(onPressed: () => Navigator.pop(c, true), child: const Text('মুছুন')),
        ]));
      if (ok == true) {
        for (final json in Store.list('customPoses')) {
          await deletePoseImage(json);
        }
        await Store.p.remove('customPoses');
        if (mounted) {
          setState(() {});
          ScaffoldMessenger.of(context).showSnackBar(
            const SnackBar(behavior: SnackBarBehavior.floating, content: Text('সব পোজ মুছে ফেলা হয়েছে')),
          );
        }
      }
    }),
  ]);
}
