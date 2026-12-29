package ai.biggoj.app
import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
class MainActivity : Activity() {
 private lateinit var webView: WebView
 override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState)
  if(android.os.Build.VERSION.SDK_INT>=23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),41)
  webView=WebView(this); webView.settings.javaScriptEnabled=true; webView.settings.domStorageEnabled=true; webView.settings.allowFileAccess=true; webView.settings.mediaPlaybackRequiresUserGesture=false
  webView.webViewClient=WebViewClient()
  webView.webChromeClient=object:WebChromeClient(){ override fun onPermissionRequest(request:PermissionRequest){runOnUiThread{val allowed=request.resources.filter{it==PermissionRequest.RESOURCE_AUDIO_CAPTURE}.toTypedArray(); if(allowed.isNotEmpty()&&(android.os.Build.VERSION.SDK_INT<23||checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)) request.grant(allowed) else request.deny()}}}
  setContentView(webView); if(savedInstanceState==null) webView.loadUrl("file:///android_asset/public/index.html") else webView.restoreState(savedInstanceState)
 }
 override fun onSaveInstanceState(outState:Bundle){webView.saveState(outState);super.onSaveInstanceState(outState)}
}