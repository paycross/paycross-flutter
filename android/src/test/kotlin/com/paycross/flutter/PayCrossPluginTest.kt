package com.paycross.flutter

import android.app.Activity
import com.paycross.flutter.generated.FlutterError
import com.paycross.flutter.generated.PayCrossFlutterApi
import com.paycross.flutter.generated.PcFailedAttempt
import com.paycross.flutter.generated.PcAppearance
import com.paycross.flutter.generated.PcCancelled
import com.paycross.flutter.generated.PcColors
import com.paycross.flutter.generated.PcConfiguration
import com.paycross.flutter.generated.PcEnvironment
import com.paycross.flutter.generated.PcFailure
import com.paycross.flutter.generated.PcPaymentResult
import com.paycross.flutter.generated.PcPending
import com.paycross.flutter.generated.PcPrimaryButton
import com.paycross.flutter.generated.PcShapes
import com.paycross.flutter.generated.PcSuccess
import com.paycross.flutter.generated.PcTestCardPrefill
import com.paycross.flutter.generated.PcThemeMode
import com.paycross.flutter.generated.PcTypography
import com.paycross.sdk.PayCrossFailedAttempt
import com.paycross.sdk.PayCrossFailedAttemptListener
import com.paycross.sdk.PayCrossResult
import com.paycross.sdk.PendingReason
import com.paycross.sdk.Recovery
import com.paycross.sdk.ThemeMode
import io.flutter.embedding.engine.plugins.FlutterPlugin
import io.flutter.embedding.engine.plugins.activity.ActivityPluginBinding
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.PluginRegistry
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SHEET_REQUEST_CODE = 0x5043

internal class PayCrossPluginTest {

    @BeforeTest
    fun clearTheProcessWideConfiguration() {
        PayCrossPlugin().forgetConfiguration()
    }

    private fun presentPaymentError(token: String): FlutterError {
        var result: Result<PcPaymentResult>? = null
        PayCrossPlugin().presentPayment(token) { result = it }
        val error = requireNotNull(result) { "the callback was never invoked" }
            .exceptionOrNull()
        return error as? FlutterError
            ?: throw AssertionError("expected a FlutterError, got $error")
    }

    @Test
    fun presentPayment_withBlankToken_failsWithInvalidToken() {
        assertEquals("paycross_invalid_token", presentPaymentError("  ").code)
    }

    @Test
    fun presentPayment_beforeConfigure_failsWithNotConfigured() {
        assertEquals("paycross_not_configured", presentPaymentError("token").code)
    }

    @Test
    fun versionInfo_reportsPluginVersionAndNoNativeVersion() {
        val info = PayCrossPlugin().versionInfo()

        assertEquals("0.10.0", info.pluginVersion)
        assertNull(info.nativeSdkVersion)
    }

    @Test
    fun configure_registersFlutterAsTheWrapperAtThePluginVersion() {
        val registered = mutableListOf<Pair<String, String>>()
        val plugin = PayCrossPlugin { name, version -> registered += name to version }
        try {
            plugin.configure(PcConfiguration(environment = PcEnvironment.SANDBOX))
        } finally {
            plugin.forgetConfiguration()
        }

        assertEquals(listOf("Flutter" to plugin.versionInfo().pluginVersion), registered)
    }

    @Test
    fun success_carriesTheTokenOfACardThisPaymentSaved() {
        val pigeon = PayCrossResult.Success(
            transactionId = "tx-5",
            status = "success",
            amount = 1250L,
            currency = "EUR",
            savedCardToken = "tok"
        ).toPigeon() as PcSuccess

        assertEquals("tok", pigeon.savedCardToken)
    }

    @Test
    fun success_withoutASavedCard_carriesNoToken() {
        val pigeon = PayCrossResult.Success(
            transactionId = "tx-6",
            status = "success",
            amount = 1250L,
            currency = "EUR"
        ).toPigeon() as PcSuccess

        assertNull(pigeon.savedCardToken)
    }

    @Test
    fun failure_sendsTheServersOwnRecoveryValue() {
        val pigeon = PayCrossResult.Failure(
            transactionId = "tx-1",
            recovery = Recovery.UNRECOGNIZED,
            recoveryRaw = "issuer_wants_a_phone_call"
        ).toPigeon() as PcFailure

        assertEquals("issuer_wants_a_phone_call", pigeon.recovery)
    }

    @Test
    fun failure_withoutAServerValue_sendsTheCanonicalToken() {
        val pigeon = PayCrossResult.Failure(
            transactionId = "tx-2",
            recovery = Recovery.VERIFY_BEFORE_RETRY
        ).toPigeon() as PcFailure

        assertEquals("verify_before_retry", pigeon.recovery)
    }

    @Test
    fun everyRecoveryHasATokenAndNoneOfThemIsEmpty() {
        for (recovery in Recovery.entries) {
            assertEquals(
                true,
                recovery.toApiValue().isNotEmpty(),
                "$recovery produced an empty wire token"
            )
        }
    }

    @Test
    fun cancellation_carriesTheAttemptItWalkedAwayFrom() {
        val pigeon = PayCrossResult.Cancelled(transactionId = "tx-3").toPigeon()

        assertEquals("tx-3", (pigeon as PcCancelled).transactionId)
    }

    @Test
    fun cancellation_beforeAnyTransaction_carriesNone() {
        val pigeon = PayCrossResult.Cancelled(transactionId = null).toPigeon()

        assertNull((pigeon as PcCancelled).transactionId)
    }

    @Test
    fun pending_crossesAsItsOwnCaseWithTheWireReason() {
        val pigeon = PayCrossResult.Pending(
            transactionId = "tx-4",
            reason = PendingReason.POLL_TIMEOUT
        ).toPigeon()

        assertEquals("tx-4", (pigeon as PcPending).transactionId)
        assertEquals("poll_timeout", pigeon.reason)
    }

    @Test
    fun everyPendingReasonCrossesAsItsWireName() {
        val expected = mapOf(
            PendingReason.POLL_TIMEOUT to "poll_timeout",
            PendingReason.RESULT_LOST to "result_lost",
            PendingReason.SERVER_VERIFY to "server_verify"
        )

        for (reason in PendingReason.entries) {
            val pigeon = PayCrossResult.Pending(
                transactionId = null,
                reason = reason
            ).toPigeon() as PcPending

            assertEquals(expected[reason], pigeon.reason, "$reason crossed as ${pigeon.reason}")
        }
        assertEquals(expected.keys, PendingReason.entries.toSet())
    }

    @Test
    fun appearance_everyFieldReachesTheSdk() {
        val pigeon = PcAppearance(
            light = PcColors(
                brand = 0xFF1E88E5L,
                onBrand = 0xFFFFFFFFL,
                surface = 0xFFF7F7F7L,
                component = 0x80FFFFFFL,
                componentBorder = 0xFFD0D0D0L,
                text = 0xFF111111L,
                textSecondary = 0xFF666666L,
                placeholder = 0xFF999999L,
                icon = 0xFF444444L,
                error = 0xFFB3261EL
            ),
            dark = PcColors(brand = 0xFF64B5F6L),
            themeMode = PcThemeMode.DARK,
            shapes = PcShapes(cornerRadius = 16.0, buttonCornerRadius = 28.0, borderWidth = 2.0),
            primaryButton = PcPrimaryButton(
                background = 0xFF1E88E5L,
                textColor = 0xFFFFFFFFL,
                disabledBackground = 0x611E88E5L,
                disabledTextColor = 0x61FFFFFFL,
                cornerRadius = 24.0,
                height = 56.0
            ),
            typography = PcTypography(sizeScaleFactor = 1.1)
        )

        val native = pigeon.toNative()

        val light = requireNotNull(native.light)
        assertEquals(0xFF1E88E5.toInt(), light.brand)
        assertEquals(0xFFFFFFFF.toInt(), light.onBrand)
        assertEquals(0xFFF7F7F7.toInt(), light.surface)
        assertEquals(0x80FFFFFF.toInt(), light.component)
        assertEquals(0xFFD0D0D0.toInt(), light.componentBorder)
        assertEquals(0xFF111111.toInt(), light.text)
        assertEquals(0xFF666666.toInt(), light.textSecondary)
        assertEquals(0xFF999999.toInt(), light.placeholder)
        assertEquals(0xFF444444.toInt(), light.icon)
        assertEquals(0xFFB3261E.toInt(), light.error)

        assertEquals(0xFF64B5F6.toInt(), native.dark?.brand)
        assertEquals(ThemeMode.DARK, native.themeMode)

        assertEquals(16f, native.shapes?.cornerRadius)
        assertEquals(28f, native.shapes?.buttonCornerRadius)
        assertEquals(2f, native.shapes?.borderWidth)

        assertEquals(0xFF1E88E5.toInt(), native.primaryButton?.background)
        assertEquals(0xFFFFFFFF.toInt(), native.primaryButton?.textColor)
        assertEquals(0x611E88E5.toInt(), native.primaryButton?.disabledBackground)
        assertEquals(0x61FFFFFF.toInt(), native.primaryButton?.disabledTextColor)
        assertEquals(24f, native.primaryButton?.cornerRadius)
        assertEquals(56f, native.primaryButton?.height)

        assertEquals(1.1f, native.typography?.sizeScaleFactor)
    }

    @Test
    fun appearance_nullsArePreservedRatherThanZeroed() {
        val native = PcAppearance(
            light = PcColors(brand = 0xFF6750A4L),
            themeMode = PcThemeMode.SYSTEM
        ).toNative()

        assertEquals(0xFF6750A4.toInt(), native.light?.brand)
        assertNull(native.light?.surface)
        assertNull(native.light?.onBrand)
        assertNull(native.dark)
        assertNull(native.shapes)
        assertNull(native.primaryButton)
        assertNull(native.typography)
        assertEquals(ThemeMode.SYSTEM, native.themeMode)
    }

    @Test
    fun appearance_everyThemeModeMapsToItsOwnCase() {
        val expected = mapOf(
            PcThemeMode.SYSTEM to ThemeMode.SYSTEM,
            PcThemeMode.LIGHT to ThemeMode.LIGHT,
            PcThemeMode.DARK to ThemeMode.DARK
        )

        for (mode in PcThemeMode.entries) {
            assertEquals(expected[mode], PcAppearance(themeMode = mode).toNative().themeMode)
        }
        assertEquals(expected.keys, PcThemeMode.entries.toSet())
    }

    @Test
    fun aLostResultPayload_isPendingRatherThanAnError() {
        val pigeon = lostResult()

        assertEquals("result_lost", pigeon.reason)
        assertNull(pigeon.transactionId)
    }

    @Test
    fun aConfigurationThatThrowsWhilePresenting_failsTheCallAndLeavesThePluginFree() {
        var failing = false
        val plugin = PayCrossPlugin(
            applyConfiguration = { if (failing) throw IllegalStateException("init failed") },
            wrapperRegistrar = { _, _ -> }
        )
        plugin.onAttachedToActivity(bindingTo(detachedActivity()))
        try {
            plugin.configure(PcConfiguration(environment = PcEnvironment.SANDBOX))
            failing = true

            val first = presentWith(plugin)
            val second = presentWith(plugin)
            failing = false
            plugin.configure(PcConfiguration(environment = PcEnvironment.SANDBOX))

            assertEquals("paycross_not_configured", first.code)
            assertEquals("paycross_not_configured", second.code)
        } finally {
            plugin.onDetachedFromActivity()
            plugin.forgetConfiguration()
        }
    }

    @Test
    fun anotherEngineDetaching_leavesTheOpenCallToGetTheSheetsResult() {
        val listeners = mutableListOf<PluginRegistry.ActivityResultListener>()
        val first = plugin(mutableListOf(), mutableListOf())
        val second = plugin(mutableListOf(), mutableListOf())
        val results = mutableListOf<Result<PcPaymentResult>>()
        try {
            first.onAttachedToActivity(bindingTo(detachedActivity(), listeners))
            first.configure(PcConfiguration(environment = PcEnvironment.SANDBOX))
            first.presentPayment("token") { results += it }
            second.onDetachedFromEngine(engineBinding())

            assertTrue(results.isEmpty())

            listeners.first().onActivityResult(SHEET_REQUEST_CODE, Activity.RESULT_CANCELED, null)

            assertEquals(1, results.size)
            assertTrue(results.single().getOrNull() is PcCancelled)
        } finally {
            freeSheet(listeners)
            first.forgetConfiguration()
        }
    }

    @Test
    fun anotherEnginesFinishingHost_leavesTheOpenCallAndKeepsThePluginBusy() {
        val listeners = mutableListOf<PluginRegistry.ActivityResultListener>()
        val first = plugin(mutableListOf(), mutableListOf())
        val second = plugin(mutableListOf(), mutableListOf())
        var firstResult: Result<PcPaymentResult>? = null
        try {
            first.onAttachedToActivity(bindingTo(detachedActivity(), listeners))
            first.configure(PcConfiguration(environment = PcEnvironment.SANDBOX))
            first.presentPayment("token") { firstResult = it }
            second.onAttachedToActivity(bindingTo(detachedActivity(finishing = true), listeners))
            second.onDetachedFromActivity()

            assertNull(firstResult)
            assertEquals("paycross_busy", presentWith(first).code)
        } finally {
            freeSheet(listeners)
            first.forgetConfiguration()
        }
    }

    @Test
    fun aSheetLeftOpenByADestroyedActivity_keepsEveryEngineBusy() {
        val launches = mutableListOf<String>()
        val applied = mutableListOf<PcConfiguration>()
        val listeners = mutableListOf<PluginRegistry.ActivityResultListener>()
        val first = plugin(launches, applied)
        val second = plugin(launches, applied)
        var firstResult: Result<PcPaymentResult>? = null
        try {
            first.onAttachedToActivity(bindingTo(detachedActivity(), listeners))
            first.configure(PcConfiguration(environment = PcEnvironment.SANDBOX))
            first.presentPayment("token") { firstResult = it }
            first.onDetachedFromActivity()
            second.onAttachedToActivity(bindingTo(detachedActivity(), listeners))

            assertEquals("paycross_result_unknown", errorCode(firstResult))
            assertEquals("paycross_busy", presentWith(second).code)
            assertEquals(
                "paycross_busy",
                assertFailsWith<FlutterError> {
                    second.configure(PcConfiguration(environment = PcEnvironment.SANDBOX))
                }.code
            )
            assertEquals(1, launches.size)
        } finally {
            freeSheet(listeners)
            first.forgetConfiguration()
        }
    }

    @Test
    fun aLaunchThatThrows_leavesThePluginFreeForTheNextCall() {
        val launches = mutableListOf<String>()
        val listeners = mutableListOf<PluginRegistry.ActivityResultListener>()
        var failing = true
        val plugin = PayCrossPlugin(
            applyConfiguration = {},
            launchSheet = { _, token ->
                if (failing) throw IllegalStateException("no host")
                launches += token
            },
            wrapperRegistrar = { _, _ -> }
        )
        plugin.onAttachedToActivity(bindingTo(detachedActivity(), listeners))
        try {
            plugin.configure(PcConfiguration(environment = PcEnvironment.SANDBOX))
            val first = presentWith(plugin)
            failing = false

            var second: Result<PcPaymentResult>? = null
            plugin.presentPayment("token") { second = it }

            assertEquals("paycross_no_activity", first.code)
            assertNull(second)
            assertEquals(listOf("token"), launches)
        } finally {
            freeSheet(listeners)
            plugin.forgetConfiguration()
        }
    }

    @Test
    fun theSheetsResultAfterADetach_freesThePlugin() {
        val launches = mutableListOf<String>()
        val applied = mutableListOf<PcConfiguration>()
        val listeners = mutableListOf<PluginRegistry.ActivityResultListener>()
        val first = plugin(launches, applied)
        val second = plugin(launches, applied)
        var secondResult: Result<PcPaymentResult>? = null
        try {
            first.onAttachedToActivity(bindingTo(detachedActivity(), listeners))
            first.configure(PcConfiguration(environment = PcEnvironment.SANDBOX))
            first.presentPayment("token") { }
            first.onDetachedFromActivity()
            second.onAttachedToActivity(bindingTo(detachedActivity(), listeners))
            listeners.last().onActivityResult(SHEET_REQUEST_CODE, Activity.RESULT_CANCELED, null)

            second.presentPayment("token") { secondResult = it }

            assertEquals(2, launches.size)
            assertNull(secondResult)
        } finally {
            freeSheet(listeners)
            second.forgetConfiguration()
        }
    }

    @Test
    fun aFinishingHost_freesThePluginAtDetach() {
        val launches = mutableListOf<String>()
        val applied = mutableListOf<PcConfiguration>()
        val listeners = mutableListOf<PluginRegistry.ActivityResultListener>()
        val first = plugin(launches, applied)
        val second = plugin(launches, applied)
        var firstResult: Result<PcPaymentResult>? = null
        var secondResult: Result<PcPaymentResult>? = null
        try {
            first.onAttachedToActivity(bindingTo(detachedActivity(finishing = true), listeners))
            first.configure(PcConfiguration(environment = PcEnvironment.SANDBOX))
            first.presentPayment("token") { firstResult = it }
            first.onDetachedFromActivity()
            second.onAttachedToActivity(bindingTo(detachedActivity(), listeners))
            second.presentPayment("token") { secondResult = it }

            assertEquals("paycross_result_unknown", errorCode(firstResult))
            assertEquals(2, launches.size)
            assertNull(secondResult)
        } finally {
            freeSheet(listeners)
            second.forgetConfiguration()
        }
    }

    @Test
    fun aTestCardPrefill_reachesTheSdkInSandboxOnly() {
        val prefill = PcTestCardPrefill("Test", "4111111111111111", "12", "2030", "123", false)
        for (environment in listOf(PcEnvironment.SANDBOX, PcEnvironment.PRODUCTION)) {
            val applied = mutableListOf<PcConfiguration>()
            plugin(mutableListOf(), applied).configure(PcConfiguration(environment = environment, testCardPrefill = prefill))

            val expected = if (environment == PcEnvironment.SANDBOX) prefill else null
            assertEquals(expected, applied.single().testCardPrefill)
        }
    }

    @Test
    fun theGeneratedPrefill_printsNoCardData() {
        val prefill = PcTestCardPrefill("Test", "4111111111111111", "12", "2030", "123", false)
        val configuration = PcConfiguration(environment = PcEnvironment.SANDBOX, testCardPrefill = prefill)

        for (text in listOf(prefill.toString(), configuration.toString())) {
            assertFalse(text.contains("4111111111111111"))
            assertFalse(text.contains("123"))
            assertTrue(text.contains("PcTestCardPrefill(redacted)"))
        }
    }

    @Test
    fun forwardsANativeAttemptWithTheServersWord() {
        val listeners = mutableListOf<PluginRegistry.ActivityResultListener>()
        val sent = mutableListOf<Pair<String, ByteBuffer>>()
        var captured: PayCrossFailedAttemptListener? = null
        val plugin = PayCrossPlugin(
            applyConfiguration = {},
            launchSheet = { _, _ -> },
            subscribe = { _, listener ->
                captured = listener
                val stop: () -> Unit = {}
                stop
            },
            wrapperRegistrar = { _, _ -> }
        )
        plugin.onAttachedToEngine(engineBinding { channel, message -> sent += channel to message })
        plugin.onAttachedToActivity(bindingTo(detachedActivity(), listeners))
        try {
            plugin.configure(PcConfiguration(environment = PcEnvironment.SANDBOX))
            plugin.presentPayment("token") {}

            requireNotNull(captured).onFailedAttempt(
                PayCrossFailedAttempt("tx-1", Recovery.UNRECOGNIZED, "issuer_wants_a_phone_call")
            )

            val (channel, message) = sent.single()
            assertTrue(channel.contains("PayCrossFlutterApi.onFailedAttempt"))
            message.rewind()
            val arguments = PayCrossFlutterApi.codec.decodeMessage(message) as List<*>
            val attempt = arguments.single() as PcFailedAttempt
            assertEquals("tx-1", attempt.transactionId)
            assertEquals("issuer_wants_a_phone_call", attempt.recovery)
        } finally {
            freeSheet(listeners)
            plugin.forgetConfiguration()
        }
    }

    @Test
    fun unsubscribesWhenTheSheetAnswers() {
        for (launchThrows in listOf(false, true)) {
            val listeners = mutableListOf<PluginRegistry.ActivityResultListener>()
            var unsubscribed = 0
            val plugin = PayCrossPlugin(
                applyConfiguration = {},
                launchSheet = { _, _ -> if (launchThrows) throw IllegalStateException("no host") },
                subscribe = { _, _ ->
                    val stop: () -> Unit = { unsubscribed++ }
                    stop
                },
                wrapperRegistrar = { _, _ -> }
            )
            plugin.onAttachedToActivity(bindingTo(detachedActivity(), listeners))
            try {
                plugin.configure(PcConfiguration(environment = PcEnvironment.SANDBOX))
                plugin.presentPayment("token") {}
                freeSheet(listeners)

                assertEquals(1, unsubscribed)
            } finally {
                freeSheet(listeners)
                plugin.forgetConfiguration()
            }
        }
    }

    @Test
    fun resubscribesOnTheRecreatedActivity() {
        val listeners = mutableListOf<PluginRegistry.ActivityResultListener>()
        val log = mutableListOf<Pair<String, Activity>>()
        val first = detachedActivity()
        val second = detachedActivity()
        val plugin = PayCrossPlugin(
            applyConfiguration = {},
            launchSheet = { _, _ -> },
            subscribe = { activity, _ ->
                log += "subscribe" to activity
                val stop: () -> Unit = { log += "unsubscribe" to activity }
                stop
            },
            wrapperRegistrar = { _, _ -> }
        )
        plugin.onAttachedToActivity(bindingTo(first, listeners))
        try {
            plugin.configure(PcConfiguration(environment = PcEnvironment.SANDBOX))
            plugin.presentPayment("token") {}
            plugin.onDetachedFromActivityForConfigChanges()
            plugin.onReattachedToActivityForConfigChanges(bindingTo(second, listeners))

            assertEquals(
                listOf("subscribe" to first, "unsubscribe" to first, "subscribe" to second),
                log.toList<Pair<String, Activity>>()
            )
        } finally {
            freeSheet(listeners)
            plugin.forgetConfiguration()
        }
    }

    private fun plugin(launches: MutableList<String>, applied: MutableList<PcConfiguration>) = PayCrossPlugin(
        applyConfiguration = { applied += it },
        launchSheet = { _, token -> launches += token },
        wrapperRegistrar = { _, _ -> }
    )

    private fun errorCode(result: Result<PcPaymentResult>?): String? =
        (requireNotNull(result) { "the callback was never invoked" }.exceptionOrNull() as? FlutterError)?.code

    private fun freeSheet(listeners: List<PluginRegistry.ActivityResultListener>) {
        listeners.forEach { it.onActivityResult(SHEET_REQUEST_CODE, Activity.RESULT_CANCELED, null) }
    }

    private fun presentWith(plugin: PayCrossPlugin): FlutterError {
        var result: Result<PcPaymentResult>? = null
        plugin.presentPayment("token") { result = it }
        val error = requireNotNull(result) { "the callback was never invoked" }
            .exceptionOrNull()
        return error as? FlutterError
            ?: throw AssertionError("expected a FlutterError, got $error")
    }

    // The unit-test android.jar cannot run Activity's constructor, so the instance is allocated without it.
    private fun detachedActivity(finishing: Boolean = false): HostActivity {
        val host = allocate(HostActivity::class.java)
        host.finishing = finishing
        return host
    }

    // WHY: the binding's constructor wants a whole engine, and a detach reads only its messenger.
    private fun engineBinding(
        onSend: (String, ByteBuffer) -> Unit = { _, _ -> }
    ): FlutterPlugin.FlutterPluginBinding {
        val binding = allocate(FlutterPlugin.FlutterPluginBinding::class.java)
        val messenger = FlutterPlugin.FlutterPluginBinding::class.java.getDeclaredField("binaryMessenger")
        messenger.isAccessible = true
        messenger.set(
            binding,
            Proxy.newProxyInstance(
                BinaryMessenger::class.java.classLoader,
                arrayOf(BinaryMessenger::class.java)
            ) { _, method, args ->
                if (method.name == "send") onSend(args[0] as String, args[1] as ByteBuffer)
                null
            }
        )
        return binding
    }

    private fun <T> allocate(type: Class<T>): T {
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val field = unsafeClass.getDeclaredField("theUnsafe")
        field.isAccessible = true
        val unsafe = field.get(null)
        val allocateInstance = unsafeClass.getMethod("allocateInstance", Class::class.java)
        return type.cast(allocateInstance.invoke(unsafe, type))
    }

    private fun bindingTo(
        activity: Activity,
        listeners: MutableList<PluginRegistry.ActivityResultListener> = mutableListOf()
    ): ActivityPluginBinding =
        Proxy.newProxyInstance(
            ActivityPluginBinding::class.java.classLoader,
            arrayOf(ActivityPluginBinding::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getActivity" -> activity
                "addActivityResultListener" -> listeners.add(args[0] as PluginRegistry.ActivityResultListener)
                else -> null
            }
        } as ActivityPluginBinding

    private class HostActivity : Activity() {
        var finishing = false

        override fun isFinishing() = finishing
    }
}
