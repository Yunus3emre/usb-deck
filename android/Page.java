package local.usbses;

import android.widget.LinearLayout;
import android.widget.ScrollView;

/**
 * One page of the deck. MainActivity owns the connection, the state from the bridge and the frame (rail and
 * header); a page builds its views into the body and keeps them in step with that state.
 */
abstract class Page {
 final MainActivity a;
 /** Set by pages that scroll, so a rebuild can keep the position. */
 ScrollView scroll;

 Page(MainActivity activity){a=activity;}
 /** Sent to the bridge as VIEW:&lt;id&gt; so it only sends what this page shows (see MainActivity's page ids). */
 abstract int id();
 abstract String title();
 abstract String icon();
 /** The page's colour: its rail tab, header icon and section captions. */
 abstract int accent();
 /** Builds the page into body; tools is the space in the header next to the title. */
 abstract void build(LinearLayout body,LinearLayout tools);
 /** After every state from the bridge, connection change and build. */
 void refresh(){}
 /** Once a second while the page is open. */
 void tick(){}
 /** True when new state changed what the page lists, so it must be built again (refresh is enough otherwise). */
 boolean outdated(boolean wasConnected,boolean launchersChanged){return false;}
 /** The user opened another page. */
 void leave(){}
}
