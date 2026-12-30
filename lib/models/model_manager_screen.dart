import 'dart:async';

import 'package:background_downloader/background_downloader.dart';
import 'package:flutter/material.dart';

import 'model_manager.dart';

class ModelManagerScreen extends StatefulWidget {
  const ModelManagerScreen({super.key});
  @override
  State<ModelManagerScreen> createState() => _ModelManagerScreenState();
}

class _ModelManagerScreenState extends State<ModelManagerScreen> {
  final manager = OfflineModelManager.instance;
  final Map<String, InstalledModel?> installed = {};
  final Map<String, int> expectedSizes = {};
  final Set<String> verifying = {};
  final Map<String, String> errors = {};
  bool wifiOnly = true;
  bool loading = true;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    try {
      await manager.initialize();
      wifiOnly = await manager.wifiOnly();
      final transfers = await manager.restoreTransfers();
      for (final model in modelCatalog) {
        final currentModel = await manager.inspect(model);
        installed[model.id] = currentModel;
        final transfer = transfers[model.id];
        if (transfer != null) {
          if (currentModel?.valid == true) {
            await manager.forgetTransfer(model);
          } else {
            _watch(model, transfer);
          }
        }
      }
    } catch (e) {
      errors['screen'] = 'মডেল ম্যানেজার চালু করা যায়নি: $e';
    }
    if (mounted) setState(() => loading = false);
  }

  void _watch(ModelCatalogEntry model, Transfer transfer) {
    transfer.statusNotifier.addListener(() {
      if (!mounted) return;
      setState(() {});
      if (transfer.status == TaskStatus.complete) {
        unawaited(_verifyAndInstall(model, transfer));
      }
    });
    if (transfer.status == TaskStatus.complete) {
      unawaited(_verifyAndInstall(model, transfer));
    }
  }

  Future<void> _verifyAndInstall(ModelCatalogEntry model, Transfer transfer) async {
    if (verifying.contains(model.id)) return;
    if (!expectedSizes.containsKey(model.id)) {
      try {
        final quote = await manager.quote(model);
        expectedSizes[model.id] = quote.sizeBytes;
      } catch (e) {
        if (mounted) setState(() => errors[model.id] = 'ফাইলের মাপ যাচাই করা যায়নি: $e');
        return;
      }
    }
    verifying.add(model.id);
    if (mounted) setState(() => errors.remove(model.id));
    try {
      await manager.installVerified(model, transfer, expectedSizes[model.id]!);
      installed[model.id] = await manager.inspect(model);
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(content: Text('${model.name} ইনস্টল হয়েছে। ক্যামেরায় চালু করতে অ্যাপ আবার খুলুন।')),
        );
      }
    } catch (e) {
      if (mounted) setState(() => errors[model.id] = 'যাচাই/ইনস্টল ব্যর্থ: $e');
    } finally {
      verifying.remove(model.id);
      if (mounted) setState(() {});
    }
  }

  Future<void> _download(ModelCatalogEntry model) async {
    try {
      final quote = await manager.quote(model);
      final requiredBytes = quote.sizeBytes + 32 * 1024 * 1024;
      final enoughSpace = quote.availableBytes == 0 || quote.availableBytes >= requiredBytes;
      final lowRam = quote.totalRamBytes > 0 &&
          quote.totalRamBytes < model.minimumRamMb * 1024 * 1024;
      if (!mounted) return;
      final accepted = await showDialog<bool>(
        context: context,
        builder: (dialogContext) => AlertDialog(
          title: Text('${model.name} ডাউনলোড করবেন?'),
          content: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(model.description),
              const SizedBox(height: 12),
              _detail('ডাউনলোড সাইজ', formatModelBytes(quote.sizeBytes)),
              _detail('ফোনে খালি জায়গা', quote.availableBytes == 0
                  ? 'যাচাই করা যায়নি'
                  : formatModelBytes(quote.availableBytes)),
              _detail('RAM', quote.totalRamBytes == 0
                  ? 'যাচাই করা যায়নি'
                  : formatModelBytes(quote.totalRamBytes)),
              _detail('সংস্করণ', 'v${model.version}'),
              _detail('লাইসেন্স', model.license),
              _detail('উৎস', model.source),
              _detail('নেটওয়ার্ক', wifiOnly ? 'শুধু Wi-Fi' : 'Wi-Fi / মোবাইল ডেটা'),
              if (!enoughSpace)
                const Padding(
                  padding: EdgeInsets.only(top: 8),
                  child: Text('ফোনে পর্যাপ্ত খালি জায়গা নেই। আগে কিছু জায়গা খালি করুন।',
                      style: TextStyle(color: Colors.orangeAccent)),
                ),
              if (lowRam)
                const Padding(
                  padding: EdgeInsets.only(top: 8),
                  child: Text('এই মডেলের জন্য ফোনের RAM কম হতে পারে।',
                      style: TextStyle(color: Colors.orangeAccent)),
                ),
              const SizedBox(height: 8),
              const Text('মডেলটি Google থেকে ফোনে ডাউনলোড হবে। কোনো ছবি বা ভিডিও আপলোড হবে না।'),
            ],
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(dialogContext, false),
              child: const Text('এখন নয়'),
            ),
            FilledButton(
              onPressed: enoughSpace ? () => Navigator.pop(dialogContext, true) : null,
              child: const Text('অনুমতি দিন ও ডাউনলোড'),
            ),
          ],
        ),
      );
      if (accepted != true || !mounted) return;
      final transfer = await manager.start(model, wifiOnly: wifiOnly);
      _watch(model, transfer);
      setState(() {
        expectedSizes[model.id] = quote.sizeBytes;
        errors.remove(model.id);
      });
    } catch (e) {
      if (mounted) setState(() => errors[model.id] = 'ডাউনলোড শুরু করা যায়নি: $e');
    }
  }

  Widget _detail(String label, String value) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 2),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Expanded(child: Text(label, style: const TextStyle(color: Colors.white70))),
            const SizedBox(width: 12),
            Flexible(child: Text(value, textAlign: TextAlign.end)),
          ],
        ),
      );

  Future<void> _delete(ModelCatalogEntry model) async {
    final accepted = await showDialog<bool>(
      context: context,
      builder: (c) => AlertDialog(
        title: const Text('মডেল মুছবেন?'),
        content: Text('${model.name} মুছে যাবে। প্রয়োজন হলে পরে আবার ডাউনলোড করতে পারবেন।'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('না')),
          FilledButton(onPressed: () => Navigator.pop(c, true), child: const Text('মুছুন')),
        ],
      ),
    );
    if (accepted != true) return;
    try {
      await manager.delete(model);
      installed[model.id] = null;
      if (mounted) setState(() => errors.remove(model.id));
    } catch (e) {
      if (mounted) setState(() => errors[model.id] = 'মডেল মোছা যায়নি: $e');
    }
  }

  Future<void> _retry(ModelCatalogEntry model) async {
    final old = manager.transferFor(model.id);
    if (old != null && old.status == TaskStatus.paused) {
      await old.resume();
      return;
    }
    if (old != null && old.status == TaskStatus.failed) {
      await old.resume();
      return;
    }
    await _download(model);
  }

  String _status(ModelCatalogEntry model, Transfer? transfer) {
    if (verifying.contains(model.id)) return 'ফাইল যাচাই হচ্ছে…';
    if (installed[model.id]?.valid == true) return 'ইনস্টল করা · v${model.version}';
    if (installed[model.id] != null) return 'আপডেট বা ফাইলের integrity যাচাই প্রয়োজন';
    if (transfer == null) return 'ডাউনলোডের জন্য প্রস্তুত';
    if (transfer.status == TaskStatus.running) return 'ডাউনলোড হচ্ছে';
    if (transfer.status == TaskStatus.paused) return 'বিরতি দেওয়া হয়েছে';
    if (transfer.status == TaskStatus.enqueued || transfer.status == TaskStatus.waitingToRetry) {
      return transfer.isWaitingForWiFi ? 'Wi-Fi-এর অপেক্ষায়' : 'শুরু হওয়ার অপেক্ষায়';
    }
    if (transfer.status == TaskStatus.failed) return 'ডাউনলোড ব্যর্থ';
    if (transfer.status == TaskStatus.canceled) return 'ডাউনলোড বাতিল';
    if (transfer.status == TaskStatus.complete) return 'যাচাইয়ের অপেক্ষায়';
    return transfer.status.toString().split('.').last;
  }

  Widget _modelCard(ModelCatalogEntry model) {
    final transfer = manager.transferFor(model.id);
    final isInstalled = installed[model.id]?.valid == true;
    final isActive = transfer != null &&
        (transfer.status == TaskStatus.running ||
            transfer.status == TaskStatus.enqueued ||
            transfer.status == TaskStatus.waitingToRetry ||
            transfer.status == TaskStatus.paused);
    return Card(
      margin: const EdgeInsets.only(bottom: 12),
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                const Icon(Icons.memory),
                const SizedBox(width: 10),
                Expanded(child: Text(model.name, style: Theme.of(context).textTheme.titleMedium)),
                if (isInstalled) const Icon(Icons.verified, color: Colors.greenAccent),
              ],
            ),
            const SizedBox(height: 8),
            Text(model.description),
            const SizedBox(height: 8),
            Text('v${model.version} · ${model.license}',
                style: Theme.of(context).textTheme.bodySmall),
            const SizedBox(height: 8),
            Text(_status(model, transfer),
                style: TextStyle(
                  color: isInstalled ? Colors.greenAccent : Colors.white70,
                  fontWeight: FontWeight.w600,
                )),
            if (transfer != null && isActive)
              ValueListenableBuilder<double?>(
                valueListenable: transfer.progressNotifier,
                builder: (context, progress, _) => Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const SizedBox(height: 8),
                    LinearProgressIndicator(value: progress),
                    const SizedBox(height: 4),
                    Text(progress == null ? 'ডাউনলোড হচ্ছে…' : '${(progress * 100).toStringAsFixed(0)}%'),
                  ],
                ),
              ),
            if (errors[model.id] != null) ...[
              const SizedBox(height: 8),
              Text(errors[model.id]!, style: const TextStyle(color: Colors.orangeAccent)),
            ],
            const SizedBox(height: 8),
            Wrap(
              spacing: 8,
              children: [
                if (isActive) ...[
                  if (transfer.status == TaskStatus.running)
                    OutlinedButton.icon(
                      onPressed: () => transfer.pause(),
                      icon: const Icon(Icons.pause),
                      label: const Text('বিরতি'),
                    ),
                  if (transfer.status == TaskStatus.paused)
                    OutlinedButton.icon(
                      onPressed: () => transfer.resume(),
                      icon: const Icon(Icons.play_arrow),
                      label: const Text('আবার চালু'),
                    ),
                  OutlinedButton.icon(
                    onPressed: () async {
                      await manager.cancel(model, transfer);
                      if (mounted) setState(() {});
                    },
                    icon: const Icon(Icons.close),
                    label: const Text('বাতিল'),
                  ),
                ] else if (isInstalled) ...[
                  OutlinedButton.icon(
                    onPressed: () => _delete(model),
                    icon: const Icon(Icons.delete_outline),
                    label: const Text('মুছুন'),
                  ),
                ] else ...[
                  FilledButton.icon(
                    onPressed: verifying.contains(model.id) ? null : () => _download(model),
                    icon: const Icon(Icons.download),
                    label: Text(installed[model.id] == null ? 'ডাউনলোড' : 'আপডেট / পুনরায় ডাউনলোড'),
                  ),
                ],
                if (transfer != null &&
                    (transfer.status == TaskStatus.failed || transfer.status == TaskStatus.canceled))
                  TextButton(onPressed: () => _retry(model), child: const Text('পুনরায় চেষ্টা')),
              ],
            ),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: const Text('অফলাইন মডেল ম্যানেজার')),
        body: loading
            ? const Center(child: CircularProgressIndicator())
            : ListView(
                padding: const EdgeInsets.all(16),
                children: [
                  const Text(
                    'ঐচ্ছিক মডেলগুলো ফোনেই থাকবে। ডাউনলোড না করলেও মূল pose matching এবং rule-based coaching চলবে।',
                  ),
                  const SizedBox(height: 12),
                  SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    title: const Text('শুধু Wi-Fi-তে ডাউনলোড'),
                    subtitle: const Text('মোবাইল ডেটা ব্যবহার করতে চাইলে বন্ধ করুন'),
                    value: wifiOnly,
                    onChanged: (value) async {
                      await manager.setWifiOnly(value);
                      if (mounted) setState(() => wifiOnly = value);
                    },
                  ),
                  if (errors['screen'] != null)
                    Text(errors['screen']!, style: const TextStyle(color: Colors.orangeAccent)),
                  const SizedBox(height: 8),
                  for (final model in modelCatalog) _modelCard(model),
                  const SizedBox(height: 8),
                  const Text(
                    'নিরাপত্তা: HTTPS source, app-pinned SHA-256, temporary download এবং যাচাই শেষে atomic activation। মডেল ফাইল মুছলে অ্যাপ rule-based fallback ব্যবহার করবে।',
                    style: TextStyle(color: Colors.white70),
                  ),
                ],
              ),
      );
}
