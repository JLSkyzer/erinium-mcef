package fr.eriniumgroup.mcef.client;
import java.nio.file.*;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
class DevPageResourcesTest {
 @TempDir Path temp;
 @Test void boundedRootAndMissing()throws Exception{Path root=Files.createDirectory(temp.resolve("html")).toRealPath();Files.writeString(root.resolve("index.html"),"one");assertEquals(root.resolve("index.html"),DevPageResources.locate(root,"index.html"));assertNull(DevPageResources.locate(root,"missing.html"));assertThrows(IOException.class,()->DevPageResources.locate(root,"../private.html"));assertThrows(IOException.class,()->DevPageResources.locate(root,"/private.html"));assertThrows(IOException.class,()->DevPageResources.locate(root,"c:/private.html"));}
 @Test void externalLinkRejectedWhenEnvironmentCanCreateIt()throws Exception{Path root=Files.createDirectory(temp.resolve("html")).toRealPath();Path external=Files.writeString(temp.resolve("private.html"),"private");try{Files.createSymbolicLink(root.resolve("linked.html"),external);}catch(IOException|UnsupportedOperationException ex){org.junit.jupiter.api.Assumptions.assumeTrue(false,"native symlink unavailable");}assertThrows(IOException.class,()->DevPageResources.locate(root,"linked.html"));}
}
