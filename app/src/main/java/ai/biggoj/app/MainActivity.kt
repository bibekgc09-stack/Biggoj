package ai.biggoj.app
import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
class MainActivity : ComponentActivity() {
 private lateinit var webView: WebView
 override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState)
  if(ContextCompat.checkSelfPermission(this,Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) ActivityCompat.requestPermissions(this,arrayOf(Manifest.permission.RECORD_AUDIO),41)
  webView=WebView(this); webView.settings.javaScriptEnabled=true; webView.settings.domStorageEnabled=true; webView.settings.allowFileAccess=true; webView.settings.mediaPlaybackRequiresUserGesture=false
  webView.webViewClient=WebViewClient()
  webView.webChromeClient=object:WebChromeClient(){ override fun onPermissionRequest(request:PermissionRequest){runOnUiThread{val allowed=request.resources.filter{it==PermissionRequest.RESOURCE_AUDIO_CAPTURE}.toTypedArray(); if(allowed.isNotEmpty()&&ContextCompat.checkSelfPermission(this@MainActivity,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) request.grant(allowed) else request.deny()}}}
  setContentView(webView); if(savedInstanceState==null) webView.loadUrl("file:///android_asset/public/index.html") else webView.restoreState(savedInstanceState)
 }
 override fun onSaveInstanceState(outState:Bundle){webView.saveState(outState);super.onSaveInstanceState(outState)}
}