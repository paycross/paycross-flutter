import 'dart:io';

import 'package:flutter_test/flutter_test.dart';

// WHY: the script reads its three files by relative path, so it runs in a scratch root that holds them.
const _rawLines = <String, String>{
  'lib/src/generated/paycross_api.g.dart':
      "  return 'PcTestCardPrefill(cardholderName: x, cvv: y)';",
  'android/src/main/kotlin/com/paycross/flutter/generated/PayCrossApi.g.kt':
      '    return "PcTestCardPrefill(cardholderName=x, cvv=y)"',
  'ios/paycross_flutter/Sources/paycross_flutter/generated/PayCrossApi.g.swift':
      '    return "PcTestCardPrefill(cardholderName: x, cvv: y)"',
};

void main() {
  test('a second run leaves the redacted generated files byte-identical', () {
    final root = Directory.systemTemp.createTempSync('redact_pigeon_');
    addTearDown(() => root.deleteSync(recursive: true));
    for (final entry in _rawLines.entries) {
      File('${root.path}/${entry.key}')
        ..createSync(recursive: true)
        ..writeAsStringSync('${entry.value}\n');
    }
    final script = File('tool/redact_pigeon.dart').absolute.path;
    ProcessResult run() =>
        Process.runSync('dart', ['run', script], workingDirectory: root.path);

    final first = run();
    expect(first.exitCode, 0, reason: '${first.stderr}');
    final paths = _rawLines.keys;
    for (final path in paths) {
      final text = File('${root.path}/$path').readAsStringSync();
      expect(text, contains('PcTestCardPrefill(redacted)'), reason: path);
      expect(text, isNot(contains('cardholderName')), reason: path);
    }
    final afterFirst = {
      for (final path in paths)
        path: File('${root.path}/$path').readAsBytesSync(),
    };

    final second = run();
    expect(second.exitCode, 0, reason: '${second.stderr}');
    for (final path in paths) {
      expect(
        File('${root.path}/$path').readAsBytesSync(),
        afterFirst[path],
        reason: path,
      );
    }
  });
}
