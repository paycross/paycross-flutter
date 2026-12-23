import 'dart:io';

// WHY: Pigeon 27 cannot omit fields from toString, and CI rejects hand-edited generated output, so the
// card number and CVV are redacted after generation.

const _statements = <String, String>{
  'lib/src/generated/paycross_api.g.dart':
      "return 'PcTestCardPrefill(redacted)';",
  'android/src/main/kotlin/com/paycross/flutter/generated/PayCrossApi.g.kt':
      'return "PcTestCardPrefill(redacted)"',
  'ios/paycross_flutter/Sources/paycross_flutter/generated/PayCrossApi.g.swift':
      'return "PcTestCardPrefill(redacted)"',
};

final _toStringLine = RegExp(
  r'''^(\s*)return ["']PcTestCardPrefill\(cardholderName''',
);

void main() {
  final rewritten = <String, String>{};
  var failed = false;
  for (final entry in _statements.entries) {
    final lines = File(entry.key).readAsLinesSync();
    if (lines.any((line) => line.trim() == entry.value)) {
      continue;
    }
    final index = lines.indexWhere(_toStringLine.hasMatch);
    if (index < 0) {
      stderr.writeln('${entry.key}: no PcTestCardPrefill toString to redact.');
      failed = true;
      continue;
    }
    final indent = _toStringLine.firstMatch(lines[index])!.group(1)!;
    lines[index] = '$indent${entry.value}';
    rewritten[entry.key] = '${lines.join('\n')}\n';
  }
  if (failed) {
    exit(1);
  }
  for (final entry in rewritten.entries) {
    File(entry.key).writeAsStringSync(entry.value);
  }
}
