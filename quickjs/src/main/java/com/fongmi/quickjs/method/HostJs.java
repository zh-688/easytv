package com.fongmi.quickjs.method;

import androidx.annotation.Keep;

import com.google.gson.Gson;
import com.whl.quickjs.wrapper.QuickJSContext;

import org.json.JSONObject;

/**
 * Standalone JS evaluation for new-style spiders (self.js.eval).
 * Each call runs in a fresh QuickJS context on the calling thread;
 * the result is returned as JSON text so python receives native
 * types. Options may carry an "input" value exposed as a global.
 */
@Keep
public final class HostJs {

    private static final Gson GSON = new Gson();

    private HostJs() {
    }

    @Keep
    public static String eval(String source, String options) throws Exception {
        QuickJSContext context = QuickJSContext.create();
        try {
            JSONObject parsed = options == null || options.isEmpty() ? new JSONObject() : new JSONObject(options);
            if (parsed.has("input")) {
                context.evaluate("var input = " + parsed.get("input").toString() + ";");
            }
            Object result = context.evaluate("JSON.stringify((function(){\n" + source + "\n})())");
            if (result == null) return "null";
            String text = result.toString();
            return text.isEmpty() || "undefined".equals(text) ? "null" : text;
        } finally {
            context.destroy();
        }
    }
}
