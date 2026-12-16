// Sofa's entry into DuckDuckGo's autoconsent (MPL-2.0, https://github.com/duckduckgo/autoconsent), bundled unchanged
// by tools/update-autoconsent.sh. esbuild wraps it in a function, so the page sees no global from it: Sofa's own
// script (consent/ConsentRefusal.kt) puts the bundle inside its closure and takes AutoConsent from there.
export { default as AutoConsent } from '@duckduckgo/autoconsent';
