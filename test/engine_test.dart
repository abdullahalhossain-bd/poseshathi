import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:posesathi/engine.dart';

void main() {
  test('parses the native payload', () {
    final s = PoseUiState.fromJson(jsonDecode(
            '{"state":"aligning","hintText":"x","scorePercent":73,"overlayPoints":[[0.5,1]],"frameAspect":0.75}')
        as Map<String, dynamic>);
    expect(s.state, 'aligning');
    expect(s.scorePercent, 73);
    expect(s.overlayPoints.single.dy, 1.0);
  });
}
