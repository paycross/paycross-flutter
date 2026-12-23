# paycross_flutter

PayCross checkout for Flutter. One call presents the native PayCross payment
UI — card form, 3-D Secure v2 challenge, saved cards, status polling — and
returns one result. No card data ever passes through Dart.

Cards on both platforms, Google Pay on Android, and Apple Pay on iOS.

## Install

```yaml
dependencies:
  paycross_flutter: ^0.9.0
```

Then raise both platform minimums: `minSdk = 24` in your app's
`android/app/build.gradle.kts`, and an iOS deployment target of at least 16.0.
Neither default is high enough, and both fail late — at the manifest merge and
at package resolution — rather than at `pub get`. iOS resolves the native SDK
through Swift Package Manager only, the default from Flutter 3.44. An app that
turned Swift Package Manager off must turn it on again: remove
`enable-swift-package-manager: false` from the `flutter: config:` block of its
`pubspec.yaml`, or run `flutter config --enable-swift-package-manager`. The
Flutter guide linked below covers both platforms.

## Quickstart

```dart
await PayCross.configure(environment: PayCrossEnvironment.sandbox);
final result = await PayCross.presentPayment(sessionToken);
switch (result) {
  case PayCrossSuccess(:final transactionId):        // paid; verify server-side
  case PayCrossFailure(:final recovery) when recovery.isRetryable: // retryable
  case PayCrossFailure():                            // declined, terminal
  case PayCrossPending(:final transactionId):        // unknown; reconcile first
  case PayCrossCancelled(:final transactionId):      // the shopper dismissed it
}
```

The [example app](example/lib/main.dart) is this quickstart as a runnable screen.

## Outcomes

Check your server on `PayCrossPending`, `PayCrossCancelled`, a thrown `unknown`
and on app restart.

**`PayCrossCancelled`**, when the shopper dismisses the sheet:

- before pressing Pay, or after a Pay that was refused (an HTTP 4xx, or
  `success: false` with no request to retry later) with no earlier attempt in
  doubt;
- after a decline that can be retried; it carries the declined transaction id;
- by cancelling 3-D Secure while the bank is still waiting for the shopper; it
  carries the transaction id.

**`PayCrossPending`**, when the payment may have gone through. The reason is
`serverVerify` unless another is named:

- Pay got no answer (a network error, an HTTP 5xx, an unreadable response, the
  retries the server asked for used up, or on iOS a success with no transaction
  id), and then the shopper cancelled or the session token expired on the open
  form; there is no transaction id;
- on Android, Pay answered success with no transaction id and the session has no
  earlier one; this is reported at once, without a cancel, and there is no
  transaction id;
- the server asked to verify before retrying;
- status polling reached its 8-minute deadline (`pollTimeout`);
- the shopper cancelled 3-D Secure and the status could not be read, or was not
  yet final (`processing`, for example); it carries the transaction id;
- the session token had already expired when the sheet was opened, also after a
  fresh app start; it carries the transaction id if one is known.

**`PayCrossSuccess` and `PayCrossFailure`**:

- A shopper who cancels 3-D Secure after the payment was already decided gets
  that decision: success, or failure (pending if the server asks to verify
  before retrying).
- A decline that must not be retried is a failure.
- A token that expires on the open form with no Pay in doubt, also after a
  decline that can be retried, is a failure whose recovery is `restart`, with no
  transaction id.
- A session the server reports as `expired` is a failure whose recovery is
  `restart`, with the session's latest transaction id.

On Android, if the host Activity is destroyed under the sheet and the Flutter
engine stays alive (a cached or add-to-app engine), the call ends at once as
`PayCrossPending` with reason `resultLost`. With a plain `FlutterActivity` the
engine is destroyed with the Activity: the call never returns, so check your
server when the app starts again.

Reporting an unknown outcome as pending and opening bank apps from 3-D Secure need the native SDK releases after Android 0.9.2 and iOS 0.9.1.

## Failed attempts

Pass `onFailedAttempt` to hear about each failed payment attempt while
`presentPayment` is still running:

```dart
final result = await PayCross.presentPayment(
  sessionToken,
  onFailedAttempt: (attempt) =>
      log('attempt failed: ${attempt.transactionId}, ${attempt.recovery}'),
);
```

`onFailedAttempt` is called for each payment attempt that fails while the sheet
is open. It is not the outcome of the payment: the returned result and your
server's webhook decide. Do not fulfil or cancel an order, or create a new
session, from it. An unanswered Pay is not reported.

The webhook is the source of truth.

Attempts are not delivered after the app or engine is gone. On Android, a host
`Activity` that is not a `LifecycleOwner` hears none (`FlutterActivity` and
`FlutterFragmentActivity` are).

## Accessibility and device data

The payment sheet is native, so its accessibility and the data it sends come
from the native SDKs this plugin pins; the [changelog](CHANGELOG.md) names the
versions. The sheet is designed to meet WCAG 2.1 level AA with TalkBack and
VoiceOver. That is a design goal checked by automated tests, not a
certification; test your own screens with a screen reader.

With a card payment the native SDKs send the device type, OS version and model,
and no device identifier. Every API call names this plugin and the native SDK
in its `User-Agent` header, as `PayCross-Flutter/<version> PayCross-Android/<version>`
or `PayCross-Flutter/<version> PayCross-iOS/<version>`. For your store
disclosures, the iOS SDK ships a privacy manifest, and the
[Android SDK README](https://github.com/paycross/payment-android-sdk#data-safety)
lists what to declare in the Play Console Data safety form.

## Documentation

- **[Flutter guide](https://developers.pay-cross.com/guides/flutter/)** — wallets,
  appearance, languages, saved cards, test identifiers, environments and errors.
- **[API reference](https://pub.dev/documentation/paycross_flutter/latest/)** on
  pub.dev.
- **[Changelog](https://developers.pay-cross.com/resources/changelogs/flutter/)** —
  built from this repo's [`CHANGELOG.md`](CHANGELOG.md) at the latest released version.
- **[Support](https://developers.pay-cross.com/resources/support/)** — questions go to support@pay-cross.com.

## Contributing and security

Report a vulnerability the way [`SECURITY.md`](SECURITY.md) describes, never as a
public issue.

## License

MIT. See [LICENSE](LICENSE).
