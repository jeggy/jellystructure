// DEB-4674 FR-13, lowered by DEB-6217: Kotlin/JS 2.3 emits ES2020 syntax that Tizen 3.0's
// Chromium 47 cannot parse (no destructuring, no let outside strict mode). Transform every
// input module, including bundled npm packages, down to ES5 before webpack emits the
// production widget. The ES5 parse guard checks the final file.
config.module = config.module || {};
config.module.rules = config.module.rules || [];
config.module.rules.push({
    test: /\.m?js$/,
    use: [{
        loader: 'babel-loader',
        options: {
            babelrc: false,
            configFile: false,
            presets: [['@babel/preset-env', {
                targets: { chrome: '47' },
                forceAllTransforms: true,
                modules: false,
                useBuiltIns: false,
            }]],
        },
    }],
});
// Webpack's own bootstrap must obey the same syntax floor as its input modules.
config.output = config.output || {};
// The default UMD wrapper passes globalThis before application code runs. Chromium 47
// has self but not globalThis, so use the browser global for webpack's bootstrap.
config.output.globalObject = 'self';
config.output.environment = Object.assign({}, config.output.environment, {
    arrowFunction: false,
    asyncFunction: false,
    bigIntLiteral: false,
    const: false,
    destructuring: false,
    dynamicImport: false,
    forOf: false,
    globalThis: false,
    methodShorthand: false,
    module: false,
    optionalChaining: false,
    templateLiteral: false,
});
// DEB-9378: no automatic public path. The default reads document.currentScript / the last <script src>, and the Samsung loader runs this
// bundle as inline text (loader.js runScript), so Tizen 3.0 and 5.0 threw "Automatic publicPath is not supported in this browser" and
// stayed on the splash. An empty path resolves a chunk against the document, which is the package's loader.html (or the server's index.html).
config.output.publicPath = '';
