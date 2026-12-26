package com.circleup.group_service.grpc;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Generates disposable test-only CA and leaf X.509 certificates (PEM cert + PKCS#8 private key)
 * inside a temporary directory using the JDK's {@code keytool} and {@link KeyStore} APIs.
 * Never uses production certificates or keys and leaves no files outside {@code dir}.
 */
final class TestMtlsCerts {

    private static final String STORE_PASSWORD = "changeit-test-only";
    private static final Base64.Encoder PEM_ENCODER =
            Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII));

    private TestMtlsCerts() {
    }

    record CertMaterial(Path certPem, Path keyPem) {
    }

    record CaBundle(Path keystore, String alias, Path certPem) {
    }

    static CaBundle createCa(Path dir, String alias, String commonName) throws Exception {
        Path ks = dir.resolve(alias + ".p12");
        runKeytool(dir, List.of(
                "-genkeypair",
                "-alias", alias,
                "-keyalg", "RSA",
                "-keysize", "2048",
                "-validity", "7",
                "-dname", "CN=" + commonName + ",O=CircleUp-Test",
                "-ext", "bc:c=ca:true",
                "-ext", "ku:c=keyCertSign,cRLSign",
                "-storetype", "PKCS12",
                "-keystore", ks.toString(),
                "-storepass", STORE_PASSWORD,
                "-keypass", STORE_PASSWORD
        ));
        Path certPem = dir.resolve(alias + ".crt");
        writeCertificatePem(ks, alias, certPem);
        return new CaBundle(ks, alias, certPem);
    }

    static CertMaterial issueLeaf(
            Path dir,
            CaBundle ca,
            String name,
            String commonName,
            String sanExtension,
            String ekuExtension) throws Exception {
        Path ks = dir.resolve(name + ".p12");
        Path csr = dir.resolve(name + ".csr");
        Path signedCert = dir.resolve(name + ".crt");
        Path keyPem = dir.resolve(name + ".key");

        runKeytool(dir, List.of(
                "-genkeypair",
                "-alias", name,
                "-keyalg", "RSA",
                "-keysize", "2048",
                "-validity", "7",
                "-dname", "CN=" + commonName + ",O=CircleUp-Test",
                "-storetype", "PKCS12",
                "-keystore", ks.toString(),
                "-storepass", STORE_PASSWORD,
                "-keypass", STORE_PASSWORD
        ));
        runKeytool(dir, List.of(
                "-certreq",
                "-alias", name,
                "-file", csr.toString(),
                "-storetype", "PKCS12",
                "-keystore", ks.toString(),
                "-storepass", STORE_PASSWORD
        ));
        runKeytool(dir, List.of(
                "-gencert",
                "-rfc",
                "-alias", ca.alias(),
                "-infile", csr.toString(),
                "-outfile", signedCert.toString(),
                "-validity", "7",
                "-ext", "bc:c=ca:false",
                "-ext", "ku:c=digitalSignature,keyEncipherment",
                "-ext", "eku=" + ekuExtension,
                "-ext", "san=" + sanExtension,
                "-storetype", "PKCS12",
                "-keystore", ca.keystore().toString(),
                "-storepass", STORE_PASSWORD,
                "-keypass", STORE_PASSWORD
        ));

        KeyStore store = loadPkcs12(ks);
        PrivateKey privateKey = (PrivateKey) store.getKey(name, STORE_PASSWORD.toCharArray());
        String pemKey = "-----BEGIN PRIVATE KEY-----\n"
                + PEM_ENCODER.encodeToString(privateKey.getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
        Files.writeString(keyPem, pemKey, StandardCharsets.US_ASCII);

        return new CertMaterial(signedCert, keyPem);
    }

    private static void writeCertificatePem(Path ks, String alias, Path certPem) throws Exception {
        KeyStore store = loadPkcs12(ks);
        Certificate cert = store.getCertificate(alias);
        String pem = "-----BEGIN CERTIFICATE-----\n"
                + PEM_ENCODER.encodeToString(cert.getEncoded())
                + "\n-----END CERTIFICATE-----\n";
        Files.writeString(certPem, pem, StandardCharsets.US_ASCII);
    }

    private static KeyStore loadPkcs12(Path ks) throws Exception {
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(ks)) {
            store.load(in, STORE_PASSWORD.toCharArray());
        }
        return store;
    }

    private static void runKeytool(Path workDir, List<String> args) throws Exception {
        boolean isWindows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        Path keytool = Path.of(System.getProperty("java.home"), "bin", isWindows ? "keytool.exe" : "keytool");
        if (!Files.isExecutable(keytool)) {
            throw new IllegalStateException("keytool executable not found at " + keytool);
        }

        String[] cmd = new String[args.size() + 1];
        cmd[0] = keytool.toString();
        for (int i = 0; i < args.size(); i++) {
            cmd[i + 1] = args.get(i);
        }

        Path outputFile = Files.createTempFile(workDir, "keytool-", ".log");
        Process process = null;
        try {
            process = new ProcessBuilder(cmd)
                    .redirectErrorStream(true)
                    .redirectOutput(outputFile.toFile())
                    .start();
            process.getOutputStream().close();

            boolean finished = process.waitFor(30, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
                String output = readOutputQuietly(outputFile);
                throw new IOException("keytool " + args.get(0) + " timed out after 30s. Output:\n" + output);
            }
            String output = readOutputQuietly(outputFile);
            if (process.exitValue() != 0) {
                throw new IOException("keytool " + args.get(0) + " failed (exit " + process.exitValue() + "):\n" + output);
            }
        } finally {
            if (process != null) {
                if (process.isAlive()) {
                    process.destroyForcibly();
                }
                closeQuietly(process.getOutputStream());
                closeQuietly(process.getInputStream());
                closeQuietly(process.getErrorStream());
            }
            Files.deleteIfExists(outputFile);
        }
    }

    private static String readOutputQuietly(Path outputFile) {
        try {
            return Files.readString(outputFile, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            return "<unable to read keytool output: " + ex.getMessage() + ">";
        }
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        try {
            closeable.close();
        } catch (IOException ignored) {
            // Best-effort cleanup of process streams
        }
    }
}
