import 'recovery.dart';

/// One payment attempt that failed while the sheet was open.
///
/// It is not the outcome of the payment.
final class PayCrossFailedAttempt {
  const PayCrossFailedAttempt({
    required this.transactionId,
    required this.recovery,
  });

  /// Null when the server refused the Pay before a transaction id was known.
  final String? transactionId;

  final PayCrossRecovery recovery;
}
