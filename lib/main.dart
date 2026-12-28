import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:image_picker/image_picker.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'camera.dart';
import 'core.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  Store.p = await SharedPreferences.getInstance();
  runApp(MaterialApp(title: 'PoseSathi', theme: theme, home: const Shell()));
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
    child: InkWell(onTap: () => open(c, const Picker()), child: SizedBox(height: 160, child: Center(
      child: Text(title, style: TextStyle(fontSize: 22, fontWeight: FontWeight.bold, color: solo ? ink : bg))))));
  @override
  Widget build(BuildContext context) => ListView(padding: const EdgeInsets.all(16), children: [
    const Text('আজ কে ছবি তুলবে?', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w600)),
    card(context, 'অন্য কেউ তুলবে', false),
    card(context, 'আমি একা', true),
  ]);
}

class Picker extends StatelessWidget {
  const Picker({super.key});
  @override
  Widget build(BuildContext context) => DefaultTabController(length: 4, child: Scaffold(
    appBar: AppBar(title: const Text('পোজ বাছুন'),
      bottom: TabBar(tabs: [for (final t in ['সব', ...tags]) Tab(text: t)])),
    body: TabBarView(children: [
      for (final t in ['সব', ...tags])
        GridView.count(crossAxisCount: 3, childAspectRatio: 3 / 4, padding: const EdgeInsets.all(16),
          children: [
            for (final p in poses.where((p) => t == 'সব' || p.tag == t))
              Card(child: InkWell(
                onTap: () => open(context, CameraScreen(p)),
                child: Column(children: [
                  Expanded(child: Padding(padding: const EdgeInsets.all(8), child: p.figure())),
                  Text(p.name),
                ]))),
          ]),
    ])));
}

class Library extends StatefulWidget {
  const Library({super.key});
  @override
  State<Library> createState() => _LibraryState();
}

class _LibraryState extends State<Library> {
  bool busy = false;

  Future<void> upload() async {
    final x = await ImagePicker().pickImage(source: ImageSource.gallery);
    if (x == null || !mounted) return;
    setState(() => busy = true);
    var msg = 'পোজ সেভ হয়েছে';
    try {
      await Store.add('customPoses', [await Engine().extractPose(x.path)]);
    } on PlatformException catch (e) {
      msg = e.code == 'NO_POSE' ? 'পোজ পাওয়া যায়নি। একজনের পুরো শরীরের ছবি দিন।' : 'ছবিটা পড়া যায়নি। আরেকটা ছবি দিন।';
    }
    if (!mounted) return;
    setState(() => busy = false);
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(msg)));
  }

  @override
  Widget build(BuildContext context) {
    final photos = Store.list('photos');
    final mine = Store.list('customPoses');
    return ListView(padding: const EdgeInsets.all(16), children: [
      FilledButton(onPressed: busy ? null : upload,
          child: Text(busy ? 'পোজ বের করা হচ্ছে…' : 'নিজের ছবি থেকে পোজ বানান')),
      const Text('শুধু পোজের পয়েন্ট ফোনে থাকে, ছবিটা রাখা হয় না।'),
      Wrap(spacing: 8, runSpacing: 8, children: [
        for (var i = 0; i < mine.length; i++)
          SizedBox(width: 104, height: 200, child: Column(children: [
            Expanded(child: InkWell(onTap: () => open(context, CameraScreen(Pose.custom(mine[i]))),
                child: Card(child: Pose.custom(mine[i]).figure()))),
            IconButton(tooltip: 'পোজ মুছুন', icon: const Icon(Icons.delete_outline), onPressed: () async {
              await Store.p.setStringList('customPoses', [...mine]..removeAt(i));
              if (mounted) setState(() {});
            }),
          ])),
      ]),
      const ListTile(title: Text('তোলা ছবি')),
      if (photos.isEmpty) const Text('এখনো ছবি নেই। ক্যামেরা বোতাম চেপে প্রথম ছবি তুলুন।'),
      Wrap(spacing: 8, runSpacing: 8, children: [
        for (final f in photos) SizedBox(width: 104, height: 140, child: photo(f)),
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
      if (ok == true) await Store.p.remove('customPoses');
    }),
  ]);
}
