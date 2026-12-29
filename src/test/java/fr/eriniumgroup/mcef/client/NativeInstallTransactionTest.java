package fr.eriniumgroup.mcef.client;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.io.IOException;
import static org.junit.jupiter.api.Assertions.*;
class NativeInstallTransactionTest {
 @TempDir Path root;
 private static void runtime(Path root,String data)throws IOException{
  Path d=Files.createDirectories(root.resolve("windows_amd64"));
  for(String n:new String[]{"jcef.dll","libcef.dll","jcef_helper.exe","icudtl.dat","resources.pak"})Files.writeString(d.resolve(n),data);
 }
 @Test void failedExtractionLeavesPriorRuntimeAndChecksum()throws Exception{
  runtime(root,"old");Path hash=root.resolve("windows_amd64.tar.gz.sha256"),pending=root.resolve("windows_amd64.tar.gz.sha256.temp");
  Files.writeString(hash,"oldHash");Files.writeString(pending,"newHash");
  assertThrows(IOException.class,()->NativeInstallTransaction.install(root,"windows_amd64",hash,pending,(p,pin)->{Files.createDirectory(p.resolve("windows_amd64"));throw new IOException("interrupted");}));
  assertEquals("old",Files.readString(root.resolve("windows_amd64/jcef.dll")));assertEquals("oldHash",Files.readString(hash));
  assertFalse(Files.exists(root.resolve(".windows_amd64.installing")));
 }
 @Test void successfulInstallIsCompleteBeforeChecksumPromotion()throws Exception{
  runtime(root,"old");Path hash=root.resolve("windows_amd64.tar.gz.sha256"),pending=root.resolve("windows_amd64.tar.gz.sha256.temp");
  Files.writeString(hash,"oldHash");Files.writeString(pending,"newHash");
  NativeInstallTransaction.install(root,"windows_amd64",hash,pending,(p,pin)->runtime(p,"new"));
  assertEquals("new",Files.readString(root.resolve("windows_amd64/jcef.dll")));assertEquals("newHash",Files.readString(hash));
  assertFalse(Files.exists(root.resolve(".windows_amd64.installing")));
 }
 @Test void interruptedSwapRecoversOldRuntime()throws Exception{
  runtime(root,"new");Path txn=Files.createDirectory(root.resolve(".windows_amd64.installing"));Path old=Files.createDirectory(txn.resolve("old"));
  for(String n:new String[]{"jcef.dll","libcef.dll","jcef_helper.exe","icudtl.dat","resources.pak"})Files.writeString(old.resolve(n),"old");
  Files.writeString(txn.resolve("old.sha256"),"oldHash");Files.writeString(txn.resolve("had-old"),"true");Files.writeString(txn.resolve("swapping"),"true");
  NativeInstallTransaction.recoverBeforeUse(root,"windows_amd64");
  assertEquals("old",Files.readString(root.resolve("windows_amd64/jcef.dll")));assertEquals("oldHash",Files.readString(root.resolve("windows_amd64.tar.gz.sha256")));
  assertFalse(Files.exists(txn));
 }
}
