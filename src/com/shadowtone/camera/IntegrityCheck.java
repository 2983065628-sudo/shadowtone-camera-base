package com.shadowtone.camera;
import android.content.Context;
/** 开源版不含签名自校验，恒通过。社区自行决定是否加入防篡改。 */
public final class IntegrityCheck {
    public static boolean enforce(Context ctx) { return true; }
}
