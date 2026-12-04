package dev.daloni.aqw.provider

import dev.daloni.aqw.model.AgentQuota
import dev.daloni.aqw.model.QuotaStatus
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

abstract class OAuthQuotaProvider : QuotaProvider {
    private val lock = Mutex()

    protected abstract fun usageRequest(credentials: ProviderCredentials): HttpRequest
    protected abstract fun parseUsage(response: HttpResponse, credentials: ProviderCredentials, now: Instant): AgentQuota
    protected abstract suspend fun refresh(ctx: ProviderContext, credentials: ProviderCredentials): ProviderCredentials

    protected open fun needsRefresh(credentials: ProviderCredentials, now: Instant): Boolean =
        credentials.accessToken.reveal().isBlank() || credentials.expiresAt?.let { it <= now + 5.minutes } == true

    protected open fun missing(now: Instant) = authMissing(now)
    protected open fun usageFailure(response: HttpResponse, now: Instant): AgentQuota = when (response.code) {
        401 -> expired(now, "http_401")
        429 -> rateLimited(now, response)
        else -> error(now, "http_${response.code}", "The quota request failed.")
    }

    protected fun checkRefreshResponse(response: HttpResponse, invalid: Boolean) {
        if (invalid || response.code == 401) throw RefreshRejected("invalid_grant")
        if (response.code !in 200..299) throw RefreshUnavailable(response)
    }

    final override suspend fun fetchQuota(ctx: ProviderContext): AgentQuota = lock.withLock {
        val now = ctx.clock.now()
        try {
            var credentials = ctx.credentials.read() ?: return@withLock missing(now)
            if (credentials.extras["auth_mode"] == "api_key") return@withLock authMissing(now, "api_key_mode")

            val owned = ctx.credentials.ownership == CredentialOwnership.OWNED
            val canRefresh = owned && credentials.refreshToken != null
            val expiresAt = credentials.expiresAt
            val expired = expiresAt != null && expiresAt <= now
            val proactive = canRefresh && needsRefresh(credentials, now)
            if (!proactive && (expired || credentials.accessToken.reveal().isBlank())) {
                return@withLock expired(now, if (owned) "invalid_grant" else "borrowed_token_expired")
            }
            if (proactive) credentials = rotate(ctx, credentials)

            var response = ctx.http.execute(usageRequest(credentials))
            if (response.code == 401 && canRefresh && !proactive) {
                credentials = rotate(ctx, credentials)
                response = ctx.http.execute(usageRequest(credentials))
            }

            val fetchedAt = ctx.clock.now()
            if (response.code == 200) parseUsage(response, credentials, fetchedAt)
            else usageFailure(response, fetchedAt)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rejected: RefreshRejected) {
            expired(now, rejected.code)
        } catch (unavailable: RefreshUnavailable) {
            if (unavailable.response.code == 429) rateLimited(now, unavailable.response)
            else error(now, "http_${unavailable.response.code}", "Unable to refresh credentials.")
        } catch (_: IOException) {
            error(now, "network", "Could not reach the quota service or read credentials.")
        } catch (_: SerializationException) {
            error(now, "parse", "The quota service returned an invalid response.")
        } catch (_: IllegalArgumentException) {
            error(now, "parse", "The quota service returned invalid data.")
        } catch (_: Exception) {
            error(now, "unavailable", "Could not obtain current quota.")
        }
    }

    private suspend fun rotate(ctx: ProviderContext, credentials: ProviderCredentials): ProviderCredentials {
        check(ctx.credentials.ownership == CredentialOwnership.OWNED)
        val refreshed = refresh(ctx, credentials)
        withContext(NonCancellable) { ctx.credentials.update(refreshed) }
        return refreshed
    }

    private fun expired(now: Instant, code: String) =
        failure(now, QuotaStatus.AUTH_EXPIRED, code, "Sign in again or update the copied credentials.")

    private class RefreshRejected(val code: String) : Exception()
    private class RefreshUnavailable(val response: HttpResponse) : Exception()
}
