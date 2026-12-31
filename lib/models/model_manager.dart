import 'dart:io';

import 'package:background_downloader/background_downloader.dart';
import 'package:crypto/crypto.dart';
import 'package:flutter/services.dart';
import 'package:http/http.dart' as http;
import 'package:path_provider/path_provider.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// Optional model packages. The pose-landmarker baseline stays bundled so
/// pose matching works offline immediately after installation.
class ModelCatalogEntry {
  const ModelCatalogEntry({
    required this.id,
    required this.name,
    required this.description,
    required this.fileName,
    required this.url,
    required this.version,
    required this.sha256,
    required this.license,
    required this.source,
    required this.minimumRamMb,
  });

  final String id;
  final String name;
  final String description;
  final String fileName;
  final String url;
  final int version;
  final String sha256;
  final String license;
  final String source;
  final int minimumRamMb;
}

const modelCatalog = <ModelCatalogEntry>[
  ModelCatalogEntry(
    id: 'background-segmentation',
    name: 'ব্যাকগ্রাউন্ড আলাদা করা',
    description: 'মানুষ ও পেছনের দৃশ্য আলাদা করে আরও ভালো background coaching দেয়।',
    fileName: 'selfie_segmenter.tflite',
    url: 'https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_segmenter/float16/latest/selfie_segmenter.tflite',
    version: 1,
    sha256: '191ac9529ae506ee0beefa6b2c945a172dab9d07d1e802a290a4e4038226658b',
    license: 'Apache-2.0 · MediaPipe model',
    source: 'Google AI Edge / MediaPipe',
    minimumRamMb: 2048,
  ),
  ModelCatalogEntry(
    id: 'face-blink-detection',
    name: 'চোখ খোলা/বন্ধ শনাক্তকরণ',
    description: 'Burst ছবিতে চোখ বন্ধ থাকার সম্ভাবনা শনাক্ত করে best-shot বাছাইয়ে সাহায্য করে।',
    fileName: 'face_landmarker.task',
    url: 'https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task',
    version: 1,
    sha256: '64184e229b263107bc2b804c6625db1341ff2bb731874b0bcc2fe6544e0bc9ff',
    license: 'Model-card Apache-2.0; bundle terms need review',
    source: 'Google AI Edge / MediaPipe',
    minimumRamMb: 2048,
  ),
  ModelCatalogEntry(
    id: 'hand-landmarks',
    name: 'হাত ও আঙুলের ভঙ্গি শনাক্তকরণ',
    description: 'চুলে হাত, কপালে হাত বা আঙুলের সূক্ষ্ম ভঙ্গি আরও ভালোভাবে ধরতে সাহায্য করে।',
    fileName: 'hand_landmarker.task',
    url: 'https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task',
    version: 1,
    sha256: 'fbc2a30080c3c557093b5ddfc334698132eb341044ccee322ccf8bcf3607cde1',
    license: 'Apache-2.0 · MediaPipe model',
    source: 'Google AI Edge / MediaPipe',
    minimumRamMb: 2048,
  ),
];

class ModelDownloadQuote {
  const ModelDownloadQuote({
    required this.sizeBytes,
    required this.availableBytes,
    required this.totalRamBytes,
  });

  final int sizeBytes;
  final int availableBytes;
  final int totalRamBytes;
}

class InstalledModel {
  const InstalledModel({required this.file, required this.valid});
  final File file;
  final bool valid;
}

class OfflineModelManager {
  OfflineModelManager._();

  static final instance = OfflineModelManager._();
  static const _platform = MethodChannel('posesathi/models');
  static const _wifiKey = 'modelManager.wifiOnly';
  static const _transferPrefix = 'modelManager.transfer.';

  final FileDownloader _downloader = FileDownloader.scoped('posesathi_models');
  final Map<String, Transfer> _transfers = {};
  final http.Client _http = http.Client();
  Future<void>? _initializing;

  Future<void> initialize() async {
    final pending = _initializing ??= _downloader.start(autoCleanDatabase: true);
    try {
      await pending;
    } catch (_) {
      _initializing = null;
      rethrow;
    }
  }

  Future<bool> wifiOnly() async {
    final prefs = await SharedPreferences.getInstance();
    return prefs.getBool(_wifiKey) ?? true;
  }

  Future<void> setWifiOnly(bool value) async {
    final prefs = await SharedPreferences.getInstance();
    await prefs.setBool(_wifiKey, value);
  }

  Future<Map<String, Object?>> _storageInfo() async {
    try {
      return await _platform.invokeMapMethod<String, Object?>('storageInfo') ??
          const <String, Object?>{};
    } on PlatformException {
      return const <String, Object?>{};
    } on MissingPluginException {
      return const <String, Object?>{};
    }
  }

  Future<Directory> modelDirectory() async {
    final info = await _storageInfo();
    final nativePath = info['modelDirectory'] as String?;
    final fallback = '${(await getApplicationSupportDirectory()).path}/posesathi/models';
    final directory = Directory(nativePath?.isNotEmpty == true ? nativePath! : fallback);
    await directory.create(recursive: true);
    return directory;
  }

  /// Metadata-only HEAD request; no model bytes are downloaded before consent.
  Future<ModelDownloadQuote> quote(ModelCatalogEntry model) async {
    final response = await _http.head(Uri.parse(model.url)).timeout(
          const Duration(seconds: 20),
        );
    if (response.statusCode != HttpStatus.ok) {
      throw HttpException('Model server returned HTTP ${response.statusCode}');
    }
    final size = int.tryParse(response.headers['content-length'] ?? '');
    if (size == null || size <= 0) {
      throw const FormatException('Model server did not provide a valid file size');
    }
    final info = await _storageInfo();
    return ModelDownloadQuote(
      sizeBytes: size,
      availableBytes: (info['availableBytes'] as num?)?.toInt() ?? 0,
      totalRamBytes: (info['totalRamBytes'] as num?)?.toInt() ?? 0,
    );
  }

  Future<InstalledModel?> inspect(ModelCatalogEntry model) async {
    final directory = await modelDirectory();
    final file = File('${directory.path}/${model.fileName}');
    if (!await file.exists()) return null;
    final digest = await sha256.bind(file.openRead()).first;
    return InstalledModel(file: file, valid: digest.toString() == model.sha256);
  }

  DownloadTask _task(
    ModelCatalogEntry model,
    String taskId, {
    required bool wifiOnly,
  }) =>
      DownloadTask(
        taskId: taskId,
        url: model.url,
        filename: '${model.id}-v${model.version}.download',
        directory: 'posesathi/model-staging',
        baseDirectory: BaseDirectory.applicationSupport,
        transferHints: const {TransferHint.largeFile},
        requiresWiFi: wifiOnly,
        retries: 3,
        stallTimeout: const Duration(seconds: 45),
        metaData: model.id,
        displayName: model.name,
      );

  Future<Transfer> start(
    ModelCatalogEntry model, {
    required bool wifiOnly,
  }) async {
    await initialize();
    final prefs = await SharedPreferences.getInstance();
    final taskId = 'psm-${model.id}-v${model.version}-${DateTime.now().microsecondsSinceEpoch}';
    await prefs.setString('$_transferPrefix${model.id}', taskId);
    await prefs.setBool('$_transferPrefix${model.id}.wifi', wifiOnly);
    final transfer = await _downloader.transfers.start(
      _task(model, taskId, wifiOnly: wifiOnly),
    );
    _transfers[model.id] = transfer;
    return transfer;
  }

  Future<Map<String, Transfer>> restoreTransfers() async {
    await initialize();
    final prefs = await SharedPreferences.getInstance();
    for (final model in modelCatalog) {
      final taskId = prefs.getString('$_transferPrefix${model.id}');
      if (taskId == null) continue;
      final wifi = prefs.getBool('$_transferPrefix${model.id}.wifi') ?? true;
      final transfer = await _downloader.transfers.getOrStart(
        _task(model, taskId, wifiOnly: wifi),
      );
      _transfers[model.id] = transfer;
    }
    return Map.unmodifiable(_transfers);
  }

  Transfer? transferFor(String modelId) => _transfers[modelId];

  Future<void> installVerified(
    ModelCatalogEntry model,
    Transfer transfer,
    int expectedSize,
  ) async {
    final result = await transfer.result;
    if (result.status != TaskStatus.complete) {
      throw StateError('Download did not complete: ${result.status}');
    }
    final staged = await transfer.file;
    final actualSize = await staged.length();
    if (actualSize != expectedSize) {
      await staged.delete().catchError((_) => staged);
      throw StateError('File size mismatch: expected ${expectedSize}, received ${actualSize}');
    }
    final actualHash = (await sha256.bind(staged.openRead()).first).toString();
    if (actualHash != model.sha256) {
      await staged.delete().catchError((_) => staged);
      throw StateError('SHA-256 verification failed. The previous model was kept.');
    }

    final directory = await modelDirectory();
    final target = File('${directory.path}/${model.fileName}');
    final backup = File('${target.path}.previous');
    if (await backup.exists()) await backup.delete();
    final hadPrevious = await target.exists();
    if (hadPrevious) await target.rename(backup.path);
    try {
      // Both files are in app-private storage. Rename activates only the
      // verified file and never exposes a partial download to native inference.
      await staged.rename(target.path);
      if (await backup.exists()) await backup.delete();
    } catch (_) {
      if (hadPrevious && await backup.exists()) await backup.rename(target.path);
      rethrow;
    }

    final prefs = await SharedPreferences.getInstance();
    await prefs.remove('$_transferPrefix${model.id}');
    await prefs.remove('$_transferPrefix${model.id}.wifi');
    _transfers.remove(model.id);
  }

  Future<void> forgetTransfer(ModelCatalogEntry model) async {
    final prefs = await SharedPreferences.getInstance();
    await prefs.remove('$_transferPrefix${model.id}');
    await prefs.remove('$_transferPrefix${model.id}.wifi');
    _transfers.remove(model.id);
  }

  Future<void> cancel(ModelCatalogEntry model, Transfer transfer) async {
    await transfer.cancel();
    await forgetTransfer(model);
  }

  Future<void> delete(ModelCatalogEntry model) async {
    final transfer = _transfers[model.id];
    if (transfer != null && !transfer.status.isFinalState) {
      await transfer.cancel();
    }
    final installed = await inspect(model);
    if (installed != null && await installed.file.exists()) {
      await installed.file.delete();
    }
    await forgetTransfer(model);
  }
}

String formatModelBytes(int bytes) {
  if (bytes < 1024) return '$bytes B';
  if (bytes < 1024 * 1024) return '${(bytes / 1024).toStringAsFixed(0)} KB';
  return '${(bytes / (1024 * 1024)).toStringAsFixed(2)} MB';
}
