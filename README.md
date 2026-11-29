# ماسح المستندات — MawScan

Offline Android document scanner (Arabic UI): camera/gallery capture, automatic
document edge detection with draggable corners, perspective correction, scan
filters (enhanced/gray/B&W via Otsu), multi-page documents with reorder,
and PDF export/share. Companion to PdfTools.

- Package: com.ahmed.mawscan — versionName 1.0.0 / versionCode 1
- Build: GitHub Actions, fixed keystore restored from keystore.enc.b64 using
  the single repo secret KEYSTORE_PASSWORD (alias mawscan, storepass == keypass).
