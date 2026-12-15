import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.Base64;

public class GenerateKeys {
    public static void main(String[] args) throws Exception {
        // Create keys directory
        Files.createDirectories(Paths.get("keys"));
        
        // Generate RSA key pair
        KeyPairGenerator keyGen = KeyPairGenerator.getInstance("RSA");
        keyGen.initialize(2048);
        KeyPair keyPair = keyGen.generateKeyPair();
        
        PrivateKey privateKey = keyPair.getPrivate();
        PublicKey publicKey = keyPair.getPublic();
        
        // Save private key (PKCS#8)
        String privateKeyPem = "-----BEGIN PRIVATE KEY-----\n" +
                Base64.getEncoder().encodeToString(privateKey.getEncoded()) +
                "\n-----END PRIVATE KEY-----";
        Files.write(Paths.get("keys/private.pem"), privateKeyPem.getBytes());
        
        // Save public key (X.509)
        String publicKeyPem = "-----BEGIN PUBLIC KEY-----\n" +
                Base64.getEncoder().encodeToString(publicKey.getEncoded()) +
                "\n-----END PUBLIC KEY-----";
        Files.write(Paths.get("keys/public.pem"), publicKeyPem.getBytes());
        
        System.out.println("Keys generated successfully!");
        System.out.println("Private key: keys/private.pem");
        System.out.println("Public key: keys/public.pem");
        
        // Verify
        System.out.println("Private key length: " + privateKey.getEncoded().length);
        System.out.println("Public key length: " + publicKey.getEncoded().length);
    }
}