package com.example.browser

object WebDarkModeInjector {
    const val ENABLE_DARK_JS = """
        (function() {
            if (document.getElementById('__1dm_dark_mode')) return;
            var style = document.createElement('style');
            style.id = '__1dm_dark_mode';
            style.textContent = 'html { filter: invert(0.92) hue-rotate(180deg) !important; background: #0d1117 !important; } img, video, picture, canvas, [style*="background-image"] { filter: invert(1) hue-rotate(180deg) !important; }';
            (document.head || document.documentElement).appendChild(style);
        })();
    """

    const val DISABLE_DARK_JS = """
        (function() {
            var el = document.getElementById('__1dm_dark_mode');
            if (el) el.remove();
        })();
    """
}
