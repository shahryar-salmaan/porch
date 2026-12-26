#!/usr/bin/env bash
# Makes a tiny "gallery" for the test phone (run.sh): asked for a video, it hands over tiny.mp4 at once. The emulator's own
# file chooser showed the video but ignored presses (26 Dec 2026). Never part of Porch.   bash gallery.sh <out.apk>
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd); OUT=$(realpath -m "$1"); W=$(mktemp -d); trap 'rm -rf "$W"' EXIT; cd "$W"
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1); JAR=$(ls "$ANDROID_HOME"/platforms/*/android.jar | sort -V | tail -1)
mkdir -p assets src classes; cp "$HERE/tiny.mp4" assets/
cat > AndroidManifest.xml <<'X'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="porch.test.gallery" android:versionCode="1" android:versionName="1">
  <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="30" />
  <application android:label="Test gallery">
    <activity android:name=".Pick" android:exported="true" android:theme="@android:style/Theme.NoDisplay">
      <intent-filter><action android:name="android.intent.action.OPEN_DOCUMENT" /><category android:name="android.intent.category.DEFAULT" /><category android:name="android.intent.category.OPENABLE" /><data android:mimeType="video/*" /><data android:mimeType="*/*" /></intent-filter>
      <intent-filter><action android:name="android.intent.action.OPEN_DOCUMENT" /><category android:name="android.intent.category.DEFAULT" /><data android:mimeType="video/*" /><data android:mimeType="*/*" /></intent-filter>
    </activity>
    <provider android:name=".Files" android:authorities="porch.test.gallery" android:exported="true" android:grantUriPermissions="true" />
  </application>
</manifest>
X
cat > src/Pick.java <<'X'
package porch.test.gallery;
public class Pick extends android.app.Activity {
  @Override protected void onCreate(android.os.Bundle b) {
    super.onCreate(b);
    setResult(RESULT_OK, new android.content.Intent().setData(android.net.Uri.parse("content://porch.test.gallery/tiny.mp4")).addFlags(1));
    finish();
  }
}
X
cat > src/Files.java <<'X'
package porch.test.gallery;
import android.content.*; import android.database.*; import android.net.Uri; import android.os.ParcelFileDescriptor; import java.io.*;
public class Files extends ContentProvider {
  @Override public boolean onCreate() { return true; }
  @Override public String getType(Uri u) { return "video/mp4"; }
  private File file() throws IOException {
    File f = new File(getContext().getCacheDir(), "tiny.mp4");
    if (!f.exists()) try (InputStream i = getContext().getAssets().open("tiny.mp4"); OutputStream o = new FileOutputStream(f)) { byte[] b = new byte[8192]; int n; while ((n = i.read(b)) > 0) o.write(b, 0, n); }
    return f;
  }
  @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
    try { return ParcelFileDescriptor.open(file(), ParcelFileDescriptor.MODE_READ_ONLY); } catch (IOException e) { throw new FileNotFoundException(e.toString()); }
  }
  @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
    MatrixCursor c = new MatrixCursor(new String[]{"_display_name", "_size"});
    try { c.addRow(new Object[]{"tiny.mp4", file().length()}); } catch (IOException e) { }
    return c;
  }
  @Override public Uri insert(Uri u, ContentValues v) { return null; }
  @Override public int delete(Uri u, String s, String[] a) { return 0; }
  @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
X
"$BT/aapt2" link -o app.apk --manifest AndroidManifest.xml -I "$JAR" -A assets
javac -nowarn --release 8 -cp "$JAR" -d classes src/*.java 2> javac.txt || { cat javac.txt; exit 1; }
"$BT/d8" --min-api 26 --lib "$JAR" --output . classes/porch/test/gallery/*.class
zip -q app.apk classes.dex; "$BT/zipalign" -f 4 app.apk aligned.apk
keytool -genkeypair -keystore k -storepass only-a-test -keypass only-a-test -alias t -keyalg RSA -validity 30 -dname CN=test 2> /dev/null
"$BT/apksigner" sign --ks k --ks-pass pass:only-a-test --out "$OUT" aligned.apk
