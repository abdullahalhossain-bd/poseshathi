import 'package:flutter_test/flutter_test.dart';
import 'package:posesathi/models/model_manager.dart';

void main() {
  test('optional model catalog uses unique IDs and pinned HTTPS SHA-256', () {
    final ids = modelCatalog.map((model) => model.id).toSet();
    expect(ids.length, modelCatalog.length);
    for (final model in modelCatalog) {
      expect(Uri.parse(model.url).scheme, 'https');
      expect(model.sha256, matches(RegExp(r'^[a-f0-9]{64}$')));
      expect(model.version, greaterThan(0));
      expect(model.fileName, isNot(contains('/')));
      expect(model.fileName, isNot(contains(r'\')));
    }
  });
}
