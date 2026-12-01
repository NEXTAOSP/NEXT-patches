// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.X509Certificate;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

/** Connects to the vault at its routed address using its paired certificate. */
final class CloudHttpsTransport implements CloudSnapshot.Transport {
    private static final int MAX_CHUNK = 8 * 1024 * 1024;
    private static final int MAX_SNAPSHOT = 12 * 1024 * 1024;
    private final URL mEndpoint;
    private final String mAuthorization;
    private final SSLSocketFactory mTls;
    private final boolean mUseZeroTier;
    private final X509Certificate mPairedCertificate;
    private final DirectoryRoute mDirectoryRoute;

    record DirectoryRoute(String address, int port) {}

    CloudHttpsTransport(URL endpoint, String token, X509Certificate pairedCertificate,
            boolean useZeroTier)
            throws GeneralSecurityException, IOException {
        this(endpoint, token, pairedCertificate, useZeroTier, null);
    }

    CloudHttpsTransport(URL endpoint, String token, X509Certificate pairedCertificate,
            boolean useZeroTier, DirectoryRoute directoryRoute)
            throws GeneralSecurityException, IOException {
        if (!"https".equals(endpoint.getProtocol()) || endpoint.getUserInfo() != null
                || endpoint.getQuery() != null || endpoint.getRef() != null
                || !endpoint.getPath().matches("/?") || endpoint.getHost().isEmpty()
                || !token.matches("[a-f0-9]{64}")) {
            throw new IllegalArgumentException("Invalid vault endpoint or access token");
        }
        mEndpoint = endpoint;
        mUseZeroTier = useZeroTier;
        mPairedCertificate = pairedCertificate;
        mDirectoryRoute = directoryRoute;
        mAuthorization = "Bearer " + token;
        final KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
        store.load(null, null);
        store.setCertificateEntry("vault", pairedCertificate);
        final TrustManagerFactory trust = TrustManagerFactory.getInstance(
                TrustManagerFactory.getDefaultAlgorithm());
        trust.init(store);
        final SSLContext tls = SSLContext.getInstance("TLS");
        tls.init(null, trust.getTrustManagers(), null);
        mTls = tls.getSocketFactory();
    }

    @Override
    public void putChunk(String digest, byte[] bytes) throws IOException {
        final String path = objectPath("chunks", digest);
        final Response exists = request("HEAD", path, null, 204, 404, 0);
        if (exists.status() == 204) return;
        request("PUT", path, bytes, 201, 204, 0);
    }

    @Override
    public byte[] getChunk(String digest) throws IOException {
        return request("GET", objectPath("chunks", digest), null, 200, 200, MAX_CHUNK).body();
    }

    @Override
    public String publish(byte[] snapshot) throws IOException {
        final byte[] response = request("POST", "/v1/snapshots", snapshot, 201, 201, 1024).body();
        try {
            return new JSONObject(new String(response, StandardCharsets.UTF_8))
                    .getString("snapshot");
        } catch (JSONException error) {
            throw new IOException("Invalid vault publication response", error);
        }
    }

    @Override
    public byte[] getSnapshot(String digest) throws IOException {
        return request("GET", objectPath("snapshots", digest), null, 200, 200, MAX_SNAPSHOT).body();
    }

    JSONArray listSnapshots() throws IOException, JSONException {
        final byte[] response = request("GET", "/v1/snapshot-catalog", null, 200, 200, MAX_SNAPSHOT).body();
        return new JSONArray(new String(response, StandardCharsets.UTF_8));
    }

    DirectoryRoute findBackupDevice(String fingerprint) throws IOException, JSONException {
        final byte[] response = request("GET", "/v1/devices", null, 200, 200, 65_536).body();
        final JSONObject directory = new JSONObject(new String(response, StandardCharsets.UTF_8));
        final JSONArray devices = directory.getJSONArray("devices");
        if (directory.getInt("version") != 1 || devices.length() > 128) {
            throw new IOException("Unsupported device directory");
        }
        for (int i = 0; i < devices.length(); i++) {
            final JSONObject device = devices.getJSONObject(i);
            if (!fingerprint.equals(device.getString("fingerprint"))) continue;
            final JSONArray capabilities = device.getJSONArray("capabilities");
            for (int j = 0; j < capabilities.length(); j++) {
                if (!"backup".equals(capabilities.getString(j))) continue;
                final var address = android.net.InetAddresses.parseNumericAddress(
                        device.getString("address"));
                final int port = device.getInt("port");
                if (port < 1 || port > 65535 || address.isAnyLocalAddress()
                        || address.isLoopbackAddress() || address.isMulticastAddress()
                        || address.isLinkLocalAddress()) {
                    throw new IOException("Invalid directory route");
                }
                return new DirectoryRoute(address.getHostAddress(), port);
            }
        }
        return null;
    }


    record DirectoryDevice(String name, String address, int port, String fingerprint,
            java.util.List<String> capabilities) {}

    java.util.List<DirectoryDevice> listDevices() throws IOException, JSONException {
        final byte[] response = request("GET", "/v1/devices", null, 200, 200, 65_536).body();
        final JSONObject directory = new JSONObject(new String(response, StandardCharsets.UTF_8));
        final JSONArray devices = directory.getJSONArray("devices");
        if (directory.getInt("version") != 1 || devices.length() > 128) {
            throw new IOException("Unsupported device directory");
        }
        final var result = new java.util.ArrayList<DirectoryDevice>();
        for (int i = 0; i < devices.length(); i++) {
            result.add(parseDevice(devices.getJSONObject(i)));
        }
        return java.util.List.copyOf(result);
    }

    DirectoryDevice registerDevice(String name, String address, int port, String fingerprint,
            java.util.List<String> capabilities) throws IOException, JSONException {
        final JSONArray caps = new JSONArray();
        for (String capability : capabilities) caps.put(capability);
        final byte[] payload = new JSONObject().put("name", name).put("address", address)
                .put("port", port).put("fingerprint", fingerprint)
                .put("capabilities", caps).toString().getBytes(StandardCharsets.UTF_8);
        final byte[] response = request("POST", "/v1/devices", payload, 200, 200, 65_536).body();
        return parseDevice(new JSONObject(new String(response, StandardCharsets.UTF_8)));
    }

    private static DirectoryDevice parseDevice(JSONObject device) throws IOException, JSONException {
        final var address = android.net.InetAddresses.parseNumericAddress(device.getString("address"));
        final int port = device.getInt("port");
        final String fingerprint = device.getString("fingerprint");
        final String name = device.getString("name");
        final JSONArray capabilities = device.getJSONArray("capabilities");
        if (port < 1 || port > 65535 || address.isAnyLocalAddress()
                || address.isLoopbackAddress() || address.isMulticastAddress()
                || address.isLinkLocalAddress()
                || !fingerprint.matches("[a-f0-9]{64}")
                || name.isEmpty() || name.length() > 80) {
            throw new IOException("Invalid directory entry");
        }
        final var caps = new java.util.ArrayList<String>();
        for (int j = 0; j < capabilities.length(); j++) caps.add(capabilities.getString(j));
        return new DirectoryDevice(name, address.getHostAddress(), port, fingerprint,
                java.util.List.copyOf(caps));
    }

    private static String objectPath(String collection, String digest) throws IOException {
        if (!digest.matches("[a-f0-9]{64}")) throw new IOException("Invalid object digest");
        return "/v1/" + collection + "/" + digest;
    }

    private record Response(int status, byte[] body) {}

    private Response request(String method, String path, byte[] payload, int success,
            int alternateSuccess, int maxResponse) throws IOException {
        if (mUseZeroTier) {
            return requestOverZeroTier(method, path, payload, success, alternateSuccess,
                    maxResponse);
        }
        final HttpsURLConnection connection =
                (HttpsURLConnection) new URL(mEndpoint, path).openConnection(java.net.Proxy.NO_PROXY);
        try {
            connection.setSSLSocketFactory(mTls);
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(30_000);
            connection.setRequestMethod(method);
            connection.setRequestProperty("Authorization", mAuthorization);
            if (payload != null) {
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(payload.length);
                connection.setRequestProperty("Content-Type", "application/octet-stream");
                try (var output = connection.getOutputStream()) {
                    output.write(payload);
                }
            }
            final int status = connection.getResponseCode();
            if (status != success && status != alternateSuccess) {
                throw new CloudHttpException(status);
            }
            if (maxResponse == 0) return new Response(status, new byte[0]);
            try (var input = connection.getInputStream()) {
                final byte[] response = new byte[maxResponse + 1];
                final int length = CloudSnapshot.readBlock(input, response, response.length);
                if (length > maxResponse) throw new IOException("Vault response too large");
                return new Response(status, java.util.Arrays.copyOf(response, length));
            }
        } finally {
            connection.disconnect();
        }
    }

    private Response requestOverZeroTier(String method, String path, byte[] payload, int success,
            int alternateSuccess, int maxResponse) throws IOException {
        final String urlHost = mEndpoint.getHost();
        final String host = urlHost.startsWith("[")
                ? urlHost.substring(1, urlHost.length() - 1) : urlHost;
        final int port = mEndpoint.getPort() == -1 ? 443 : mEndpoint.getPort();
        final String routedHost = mDirectoryRoute == null ? host : mDirectoryRoute.address();
        final int routedPort = mDirectoryRoute == null ? port : mDirectoryRoute.port();
        try (java.net.Socket socket = ZeroTierSystemClient.enabled()
                ? ZeroTierSystemClient.connect(routedHost, routedPort)
                : new ZeroTierTlsSocket(routedHost, routedPort);
                var tls = (SSLSocket) mTls.createSocket(socket, host, port, false)) {
            final var parameters = tls.getSSLParameters();
            if (mDirectoryRoute == null) {
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
            }
            tls.setSSLParameters(parameters);
            tls.startHandshake();
            final X509Certificate peer = (X509Certificate)
                    tls.getSession().getPeerCertificates()[0];
            if (!mPairedCertificate.equals(peer)) {
                throw new javax.net.ssl.SSLPeerUnverifiedException("Paired certificate changed");
            }
            final var output = tls.getOutputStream();
            final String headers = method + " " + path + " HTTP/1.1\r\nHost: " + urlHost + ":" + port
                    + "\r\nConnection: close\r\nAuthorization: " + mAuthorization + "\r\n"
                    + (payload == null ? "" : "Content-Length: " + payload.length + "\r\n")
                    + "\r\n";
            output.write(headers.getBytes(StandardCharsets.US_ASCII));
            if (payload != null) output.write(payload);
            output.flush();
            final var input = new BufferedInputStream(tls.getInputStream());
            final String statusLine = readLine(input);
            if (!statusLine.matches("HTTP/1\\.[01] [0-9]{3}( .*)?")) {
                throw new IOException("Invalid vault HTTP status");
            }
            final int status = Integer.parseInt(statusLine.substring(9, 12));
            if (status != success && status != alternateSuccess) {
                throw new CloudHttpException(status);
            }
            int size = -1;
            for (int i = 0; i < 64; i++) {
                final String line = readLine(input);
                if (line.isEmpty()) {
                    if (maxResponse == 0) return new Response(status, new byte[0]);
                    if (size < 0 || size > maxResponse) throw new IOException("Invalid body size");
                    final byte[] body = new byte[size];
                    if (CloudSnapshot.readBlock(input, body, size) != size) {
                        throw new IOException("Incomplete vault response");
                    }
                    return new Response(status, body);
                }
                final int colon = line.indexOf(':');
                if (colon <= 0) throw new IOException("Invalid vault header");
                final String name = line.substring(0, colon).toLowerCase(Locale.ROOT);
                if (name.equals("transfer-encoding")) throw new IOException("Invalid framing");
                if (name.equals("content-length")) {
                    final String length = line.substring(colon + 1).trim();
                    if (size >= 0 || !length.matches("[0-9]{1,9}")) {
                        throw new IOException("Invalid Content-Length");
                    }
                    size = Integer.parseInt(length);
                }
            }
            throw new IOException("Too many vault headers");
        }
    }

    private static String readLine(InputStream input) throws IOException {
        final var buffer = new ByteArrayOutputStream();
        for (int i = 0; i < 8192; i++) {
            final int value = input.read();
            if (value == '\r' && input.read() == '\n') {
                return new String(buffer.toByteArray(), StandardCharsets.US_ASCII);
            }
            if (value < 32 || value > 126) throw new IOException("Invalid vault header");
            buffer.write(value);
        }
        throw new IOException("Vault header exceeds size limit");
    }

}
