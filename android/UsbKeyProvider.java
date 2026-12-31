package local.usbses;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Binder;

/**
 * Hands the USB key to the Windows bridge: "adb shell content query --uri content://local.usbses.usb/key".
 *
 * The manifest guards it with android.permission.DUMP, which the adb shell holds and an installed app cannot be
 * granted. The row also holds the tablet's Wi-Fi address and name, for connecting once the cable is out.
 * The caller check below is a second line of defence in case a ROM hands that permission out more widely.
 */
public class UsbKeyProvider extends ContentProvider {
 private static final int ROOT_UID=0, SHELL_UID=2000;

 @Override public boolean onCreate(){return true;}

 @Override public Cursor query(Uri uri,String[] projection,String selection,String[] selectionArgs,String sortOrder){
  int caller=Binder.getCallingUid();
  if(caller!=SHELL_UID&&caller!=ROOT_UID)throw new SecurityException("USB key is only available to adb");
  MatrixCursor cursor=new MatrixCursor(new String[]{"key","address","name"});
  cursor.addRow(new Object[]{UsbKey.get(getContext()),WifiServer.address(),WifiServer.name()});
  return cursor;
 }

 @Override public String getType(Uri uri){return null;}
 @Override public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException();}
 @Override public int delete(Uri uri,String selection,String[] selectionArgs){throw new UnsupportedOperationException();}
 @Override public int update(Uri uri,ContentValues values,String selection,String[] selectionArgs){throw new UnsupportedOperationException();}
}
