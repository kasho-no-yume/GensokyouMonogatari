package com.bitsson.gensokyou.support;

import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/** Keep filtered regression runs independent of which test happens to bootstrap Minecraft first. */
public final class MinecraftBootstrapExtension implements BeforeAllCallback {
    @Override
    public void beforeAll(ExtensionContext context) {
        MinecraftTestBootstrap.ensureStarted();
    }
}
