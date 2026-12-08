package th.hansub.live.security;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Migrates the old bearer token only after the encrypted replacement is persisted.
 * If migration fails the existing token is retained for compatibility; new writes fail closed.
 */
public final class CredentialStore {
    private static final String ALIAS="hansub_cloud_token_v1", LEGACY="proxy_token",
            CIPHER="proxy_token_cipher_v1", IV="proxy_token_iv_v1";
    private CredentialStore(){}
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("hansub",Context.MODE_PRIVATE);}
    private static SecretKey key() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        if(ks.containsAlias(ALIAS)) return (SecretKey)ks.getKey(ALIAS,null);
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build());
        return g.generateKey();
    }
    public static synchronized boolean save(Context c,String token) {
        SharedPreferences p=prefs(c);
        if(token==null || token.isEmpty()) return p.edit().remove(LEGACY).remove(CIPHER).remove(IV).commit();
        try {
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,key());
            byte[] encrypted=cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
            return p.edit().putString(CIPHER,Base64.encodeToString(encrypted,Base64.NO_WRAP))
                .putString(IV,Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP)).remove(LEGACY).commit();
        }catch(Exception e){return false;}
    }
    public static synchronized String read(Context c) {
        SharedPreferences p=prefs(c);
        String encrypted=p.getString(CIPHER,null);
        if(encrypted!=null) {
            try {
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(p.getString(IV,""),Base64.NO_WRAP)));
                return new String(cipher.doFinal(Base64.decode(encrypted,Base64.NO_WRAP)),StandardCharsets.UTF_8);
            }catch(Exception e){return "";}
        }
        String old=p.getString(LEGACY,"");
        if(!old.isEmpty()) save(c,old);
        return old;
    }
}
