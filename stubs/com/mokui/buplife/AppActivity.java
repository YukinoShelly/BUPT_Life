package com.mokui.buplife;

import android.app.Activity;
import com.mokui.buplife.core.Tab;

public class AppActivity extends Activity {
    public native Tab tab(String id);
    public native void openTab(String id);
}
