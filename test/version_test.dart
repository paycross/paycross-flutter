import 'dart:io';

import 'package:flutter_test/flutter_test.dart';

String _the(String label, String path, RegExp pattern) {
  final text = File(path).readAsStringSync();
  final match = pattern.firstMatch(text);
  expect(
    match,
    isNotNull,
    reason:
        'No version found in $path for $label. The file was rewritten and this '
        'test no longer knows where to look, which is a broken guard rather '
        'than a passing one.',
  );
  return match!.group(1)!;
}

String _newestEntry() {
  final text = File('CHANGELOG.md').readAsStringSync();
  final start = RegExp(r'^## \d+\.\d+\.\d+', multiLine: true).firstMatch(text);
  expect(
    start,
    isNotNull,
    reason: 'CHANGELOG.md has no numbered release heading.',
  );
  final rest = text.substring(start!.end);
  final next = RegExp(r'^## ', multiLine: true).firstMatch(rest);
  return rest.substring(0, next?.start ?? rest.length);
}

void main() {
  test('every version site agrees with the pubspec', () {
    final pubspec = _the(
      'pubspec',
      'pubspec.yaml',
      RegExp(r'^version:\s*(\S+)\s*$', multiLine: true),
    );

    final sites = <String, String>{
      'ios/paycross_flutter/Sources/paycross_flutter/PayCrossPlugin.swift': _the(
        'the Swift constant',
        'ios/paycross_flutter/Sources/paycross_flutter/PayCrossPlugin.swift',
        RegExp(r'pluginVersion\s*=\s*"(\S+)"'),
      ),
      'android/src/main/kotlin/com/paycross/flutter/PayCrossPlugin.kt': _the(
        'the Kotlin constant',
        'android/src/main/kotlin/com/paycross/flutter/PayCrossPlugin.kt',
        RegExp(r'PLUGIN_VERSION\s*=\s*"(\S+)"'),
      ),
      'android/src/test/kotlin/com/paycross/flutter/PayCrossPluginTest.kt': _the(
        'the Kotlin assertion',
        'android/src/test/kotlin/com/paycross/flutter/PayCrossPluginTest.kt',
        RegExp(r'assertEquals\("(\S+)",\s*info\.pluginVersion\)'),
      ),
      'README.md': _the(
        'the install constraint',
        'README.md',
        RegExp(r'^\s+paycross_flutter:\s*\^(\S+)\s*$', multiLine: true),
      ),
    };

    final drifted = <String>[
      for (final site in sites.entries)
        if (site.value != pubspec) '${site.key} says ${site.value}',
    ];

    expect(
      drifted,
      isEmpty,
      reason:
          'pubspec.yaml says $pubspec. Bump every version site together, or '
          'versionInfo() reports one version to the merchant while pub '
          'resolves another.',
    );
  });

  test('the newest CHANGELOG release heading is the pubspec version', () {
    final pubspec = _the(
      'pubspec',
      'pubspec.yaml',
      RegExp(r'^version:\s*(\S+)\s*$', multiLine: true),
    );
    final newest = _the(
      'the newest release heading',
      'CHANGELOG.md',
      RegExp(r'^## (\d+\.\d+\.\d+\S*)\s*$', multiLine: true),
    );
    expect(
      newest,
      pubspec,
      reason:
          'CHANGELOG.md opens with $newest but pubspec.yaml says $pubspec. '
          'Write the release entry in the same change as the bump.',
    );
  });

  test('the newest CHANGELOG entry names the native releases it pins', () {
    final android = _the(
      'the Android pin',
      'android/build.gradle.kts',
      RegExp(r'"com\.pay-cross:paycross-android:([^"]+)"'),
    );
    final ios = _the(
      'the iOS pin',
      'ios/paycross_flutter/Package.swift',
      RegExp(r'payment-ios-sdk\.git",\s*\.upToNextMinor\(from:\s*"([^"]+)"\)'),
    );
    final named = RegExp(
      r'Pins\s+the\s+native\s+releases\s+paycross-android\s+(\d+\.\d+\.\d+)'
      r'\s+and\s+PayCross\s+(\d+\.\d+\.\d+)',
    ).firstMatch(_newestEntry());
    expect(
      named,
      isNotNull,
      reason:
          'The newest CHANGELOG entry does not say "Pins the native releases '
          'paycross-android <version> and PayCross <version>".',
    );
    expect(
      [named!.group(1), named.group(2)],
      [android, ios],
      reason:
          'The newest CHANGELOG entry names other native versions than '
          'android/build.gradle.kts and Package.swift pin.',
    );
  });
}
