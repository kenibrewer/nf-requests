/*
 * Copyright 2025, Seqera Labs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package seqeralabs.plugin

import groovy.transform.CompileStatic
import groovy.util.logging.Slf4j

import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSession
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import java.security.SecureRandom
import java.security.cert.X509Certificate

/**
 * Utility class for configuring SSL/TLS settings on HTTPS connections.
 *
 * Supports disabling hostname verification and certificate validation
 * for development/testing purposes.
 *
 * WARNING: Disabling SSL verification should only be used in development
 * environments. Production code should always verify SSL certificates.
 *
 * @author Seqera Labs
 */
@Slf4j
@CompileStatic
class SSLConfigurer {

    /**
     * Trust manager that accepts all certificates (INSECURE - use only for testing).
     */
    private static class TrustAllManager implements X509TrustManager {
        @Override
        void checkClientTrusted(X509Certificate[] chain, String authType) {
            // Trust all clients
        }

        @Override
        void checkServerTrusted(X509Certificate[] chain, String authType) {
            // Trust all servers
        }

        @Override
        X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0]
        }
    }

    /**
     * Hostname verifier that accepts all hostnames (INSECURE - use only for testing).
     */
    private static class TrustAllHostnameVerifier implements HostnameVerifier {
        @Override
        boolean verify(String hostname, SSLSession session) {
            return true
        }
    }

    /**
     * Configures SSL/TLS settings on an HTTPS connection based on the provided options.
     *
     * Supported options:
     * - verifyHostname (boolean): Enable/disable hostname verification (default: true)
     * - verifyCertificate (boolean): Enable/disable certificate validation (default: true)
     * - trustAll (boolean): Disable all SSL verification (default: false)
     *
     * @param connection The HTTPS connection to configure
     * @param config SSL configuration options
     */
    static void configure(HttpsURLConnection connection, Map<String, Object> config) {
        if (!config) {
            return
        }

        boolean verifyHostname = config.containsKey('verifyHostname') ?
            (config.verifyHostname as boolean) : true
        boolean verifyCertificate = config.containsKey('verifyCertificate') ?
            (config.verifyCertificate as boolean) : true
        boolean trustAll = config.containsKey('trustAll') ?
            (config.trustAll as boolean) : false

        if (trustAll) {
            log.warn "SSL verification disabled - this should only be used in development/testing!"
            configureTrustAll(connection)
            return
        }

        if (!verifyHostname) {
            log.warn "Hostname verification disabled - this should only be used in development/testing!"
            connection.setHostnameVerifier(new TrustAllHostnameVerifier())
        }

        if (!verifyCertificate) {
            log.warn "Certificate validation disabled - this should only be used in development/testing!"
            configureNoCertificateValidation(connection)
        }
    }

    /**
     * Configures the connection to trust all certificates and skip hostname verification.
     * INSECURE - use only for development/testing.
     *
     * @param connection The HTTPS connection to configure
     */
    private static void configureTrustAll(HttpsURLConnection connection) {
        try {
            // Create SSL context that trusts all certificates
            SSLContext sslContext = SSLContext.getInstance('TLS')
            TrustManager[] trustAllCerts = [new TrustAllManager()] as TrustManager[]
            sslContext.init(null, trustAllCerts, new SecureRandom())

            // Set the SSL socket factory
            connection.setSSLSocketFactory(sslContext.getSocketFactory())

            // Disable hostname verification
            connection.setHostnameVerifier(new TrustAllHostnameVerifier())

            log.trace "SSL configured to trust all certificates"
        } catch (Exception e) {
            log.error "Failed to configure SSL trust-all mode", e
            throw new RuntimeException("SSL configuration failed", e)
        }
    }

    /**
     * Configures the connection to skip certificate validation but keep hostname verification.
     * INSECURE - use only for development/testing.
     *
     * @param connection The HTTPS connection to configure
     */
    private static void configureNoCertificateValidation(HttpsURLConnection connection) {
        try {
            SSLContext sslContext = SSLContext.getInstance('TLS')
            TrustManager[] trustAllCerts = [new TrustAllManager()] as TrustManager[]
            sslContext.init(null, trustAllCerts, new SecureRandom())

            connection.setSSLSocketFactory(sslContext.getSocketFactory())

            log.trace "SSL configured to skip certificate validation"
        } catch (Exception e) {
            log.error "Failed to configure SSL certificate validation", e
            throw new RuntimeException("SSL configuration failed", e)
        }
    }

    /**
     * Returns default SSL configuration for production use (full verification enabled).
     *
     * @return Default SSL configuration map
     */
    static Map<String, Object> getDefaultConfig() {
        return [
            verifyHostname: true,
            verifyCertificate: true,
            trustAll: false
        ]
    }

    /**
     * Returns SSL configuration for development/testing (all verification disabled).
     * WARNING: Should never be used in production!
     *
     * @return Insecure SSL configuration map
     */
    static Map<String, Object> getInsecureConfig() {
        return [
            trustAll: true
        ]
    }
}
