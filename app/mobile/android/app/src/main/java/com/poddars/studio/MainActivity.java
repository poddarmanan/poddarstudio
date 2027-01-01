package com.poddars.studio;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(UpdaterPlugin.class);
        registerPlugin(SignInPlugin.class);
        registerPlugin(ScreenPlugin.class);
        registerPlugin(NotifyPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
