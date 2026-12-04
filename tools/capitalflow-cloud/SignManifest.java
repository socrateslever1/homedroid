import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.Base64;

/** Run in the isolated publishing job, never in the CapitalFlow build job. */
class SignManifest {
    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("keystore, payload, envelope");
        var store = KeyStore.getInstance(Path.of(args[0]).toFile(), System.getenv("HOMEDROID_KEYSTORE_PASSWORD").toCharArray());
        var alias = System.getenv("HOMEDROID_KEY_ALIAS");
        var key = (PrivateKey) store.getKey(alias, System.getenv("HOMEDROID_KEY_PASSWORD").toCharArray());
        var algo = switch (key.getAlgorithm()) {
            case "RSA" -> "SHA256withRSA";
            case "EC" -> "SHA256withECDSA";
            default -> throw new GeneralSecurityException("Unsupported key");
        };
        byte[] payload = Files.readAllBytes(Path.of(args[1]));
        if (payload.length == 0 || payload.length > 4096) throw new IllegalArgumentException("Invalid payload size");
        var signer = Signature.getInstance(algo);
        signer.initSign(key);
        signer.update("HomeDroid CapitalFlow Cloud v1\n".getBytes(StandardCharsets.UTF_8));
        signer.update(payload);
        var signature = signer.sign();
        var verifier = Signature.getInstance(algo);
        verifier.initVerify(store.getCertificate(alias));
        verifier.update("HomeDroid CapitalFlow Cloud v1\n".getBytes(StandardCharsets.UTF_8));
        verifier.update(payload);
        if (!verifier.verify(signature)) throw new GeneralSecurityException("Signature verification failed");
        var b64 = Base64.getEncoder();
        Files.writeString(Path.of(args[2]), "{\"payload\":\"" + b64.encodeToString(payload) +
            "\",\"signature\":\"" + b64.encodeToString(signature) + "\"}\n", StandardCharsets.UTF_8);
    }
}
