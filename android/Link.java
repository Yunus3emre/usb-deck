package local.usbses;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.PrintWriter;
import java.net.Socket;

/** A verified connection to the Windows bridge that carries one message at a time: over USB or over Wi-Fi. */
interface Link extends Closeable {
 /** The next message, or null once the bridge has closed the connection. */
 String read() throws IOException;
 void write(String message) throws IOException;

 /** Plain lines through adb's USB tunnel; the bytes never leave the cable. See WifiLink for the network. */
 final class Usb implements Link {
  private final Socket socket;private final BufferedReader in;private final PrintWriter out;
  Usb(Socket socket,BufferedReader in,PrintWriter out){this.socket=socket;this.in=in;this.out=out;}
  @Override public String read() throws IOException {return in.readLine();}
  @Override public void write(String message) throws IOException {out.println(message);if(out.checkError())throw new IOException("USB link closed");}
  @Override public void close() throws IOException {socket.close();}
 }
}
