package com.schoolwidget
import android.app.Activity
import android.app.AlertDialog
import android.app.ProgressDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.provider.Settings
import androidx.exifinterface.media.ExifInterface
import android.view.Gravity
import android.widget.*
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import android.webkit.JavascriptInterface
import android.annotation.SuppressLint
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
class MainActivity:Activity() {
 private val days=listOf("Пн","Вт","Ср","Чт","Пт","Сб","Вс")
 private var selectedDay=1
 private lateinit var list:LinearLayout
 private lateinit var dayBar:FrameLayout
 private lateinit var dayNavRow:LinearLayout
 private var dayNavBubble:LiquidNavBubbleView?=null
 private val dayNavButtons=mutableListOf<FrameLayout>()
 private val dayNavGlassButtons=mutableListOf<android.view.View>()
 private val dayNavDateLabels=mutableListOf<TextView>()
 private val dayNavNameLabels=mutableListOf<TextView>()
 private lateinit var info:TextView
 private var data=mutableMapOf<Int,MutableList<Lesson>>()
 private var appAccent=0xFF9B83FF.toInt()
 private var appMaterialYou=false
 private var editingWidgetId:Int?=null
 private var appGlassOpacity=42
 private var appGlassEnabled=true
 private var glassEverywhereEnabled=true
 private var appBackground=0
 private var appCompact=false
 private var appCornerStyle=1
 private var appTextScale=1.0f
 private var appAnimations=true
 private var winterTheme=false
 private var winterSnowfallEnabled=true
 private var snowfallView:WinterSnowfallView?=null
 private var ambientGlowView:AmbientGlowView?=null
 private var liquidBackdropView:LiquidBackdropView?=null
 private var appBackgroundPhotoView:ImageView?=null
 private var appBackgroundPhotoStatus:TextView?=null
 private var widgetVideoStatus:TextView?=null
 private var widgetPhotoClearButton:android.view.View?=null
 private var widgetVideoClearButton:android.view.View?=null
 private var appPhotoClearButton:android.view.View?=null
 private var collegeMode=false
 private var collegeWeekOffset=0
 private var currentTab=0
 private var activePageTransitionImage:ImageView?=null
 private var activePageTransitionBitmap:Bitmap?=null
 private var morningTimerView:TextView?=null
 private var lessonProgressBar:ProgressBar?=null
 private var commuteProgressCard:android.view.View?=null
 private var commuteProgressLabel:TextView?=null
 private var commuteProgressBar:ProgressBar?=null
 private val morningTimerHandler=Handler(Looper.getMainLooper())
 private val morningTimerTick=object:Runnable { override fun run(){ updateMorningTimer(); morningTimerHandler.postDelayed(this,1000L) } }
 private lateinit var pageHost:FrameLayout
 private lateinit var bottomBar:FrameLayout
 private lateinit var bottomNavRow:LinearLayout
 private var bottomNavBubble:LiquidNavBubbleView?=null
 private var bottomGlassWebView:WebView?=null
 private var bottomGlassReady=false
 private val bottomNavButtons=mutableListOf<LinearLayout>()
 private val bottomNavIcons=mutableListOf<TextView>()
 private val bottomNavLabels=mutableListOf<TextView>()
 private val bottomNavItems=listOf("Уроки" to "▦","Обзор" to "⌁","Виджет" to "◈","Настройки" to "⚙","Дорога" to "⌖")
 override fun onCreate(savedInstanceState:Bundle?) {
  super.onCreate(savedInstanceState)
  val studyPrefs=getSharedPreferences("school_study_mode",MODE_PRIVATE)
  collegeMode=studyPrefs.getBoolean("college_mode",false)
  data=if(collegeMode) CollegeScheduleStore.load(this,collegeWeekKey()) else ScheduleStore.load(this)
  selectedDay=todayIndex()
  loadAppAppearance()
  restoreLegacyWidgetGlassOnce()
  updateSystemBars()
  buildUi()
  render()
  requestClockPermissionIfNeeded()
  SubscriptionGate.enforce(this) { showFirstLaunchStarDialog() }
 }
 override fun onDestroy() {
  bottomGlassReady=false
  bottomGlassWebView?.apply {
   stopLoading()
   removeJavascriptInterface("SchoolWidgetNav")
   loadUrl("about:blank")
   removeAllViews()
   destroy()
  }
  bottomGlassWebView=null
  super.onDestroy()
 }
 private fun restoreLegacyWidgetGlassOnce() {
  val prefs=getSharedPreferences("school_widget_prefs",MODE_PRIVATE)
  if(!prefs.getBoolean("legacy_glass_restored_v1",false)) {
   prefs.edit().putBoolean("widget_glass",true).putBoolean("legacy_glass_restored_v1",true).apply()
  }
 }
 override fun onResume() {
  super.onResume()
  if (ScheduleProfileStore.consumeReload(this)) {
   collegeMode=getSharedPreferences("school_study_mode",MODE_PRIVATE).getBoolean("college_mode",false)
   collegeWeekOffset=0
   data=if(collegeMode) CollegeScheduleStore.load(this,collegeWeekKey()) else ScheduleStore.load(this)
   selectedDay=todayIndex()
   buildUi()
   render()
  }
  if(PremiumThemeStore.consumeRefresh(this)) {
   loadAppAppearance()
   updateSystemBars()
   if(::pageHost.isInitialized) { buildUi(); render() }
  }
  handlePremiumShortcut()
  PremiumManager.refreshIfNeeded(this) {
   val themeExpired=PremiumThemeStore.clearIfExpired(this)
   if(themeExpired && !isFinishing) {
    loadAppAppearance()
    updateSystemBars()
    if(::pageHost.isInitialized) { buildUi(); render() }
   }
  }
  morningTimerHandler.removeCallbacks(morningTimerTick)
  morningTimerHandler.post(morningTimerTick)
  liquidBackdropView?.setActive(appAnimations)
  snowfallView?.setSnowEnabled(winterTheme && winterSnowfallEnabled && appAnimations)
  ambientGlowView?.setActive(appAnimations)
  LessonStartReminderScheduler.refresh(this)
  LessonEndReminderScheduler.refresh(this)
  WidgetClock.schedule(this)
  ScheduleWidget.updateAll(this)
  UpdateChecker.check(this,false)
  SubscriptionGate.enforce(this)
 }
 override fun onPause() { morningTimerHandler.removeCallbacks(morningTimerTick); liquidBackdropView?.setActive(false); snowfallView?.setSnowEnabled(false); ambientGlowView?.setActive(false); persist(); super.onPause() }
 private fun handlePremiumShortcut() {
  val prefs=getSharedPreferences("school_premium_navigation",MODE_PRIVATE)
  val target=prefs.getString("open",null) ?: intent.getStringExtra("premium_open") ?: return
  prefs.edit().remove("open").apply()
  intent.removeExtra("premium_open")
  when(target) {
   "widgets" -> showWidgetSettings()
   "notifications" -> showLessonReminderDialog()
  }
 }
 private fun showFirstLaunchStarDialog() {
  val prefs=getSharedPreferences("school_widget_onboarding",MODE_PRIVATE)
  if(prefs.getBoolean("github_star_prompt_shown",false)) return
  val message=TextView(this).apply {
   textSize=16f
   setTextColor(0xFFE4E6F0.toInt())
   setPadding(dp(24),dp(8),dp(24),dp(8))
   val url="https://github.com/Andrey12343453/SchoolWidget"
   val full="Если тебе нравится School Widget, поддержи проект — поставь ⭐ репозиторию на GitHub.\n\n$url"
   text=android.text.SpannableString(full).apply {
    val start=full.indexOf(url)
    setSpan(android.text.style.URLSpan(url),start,start+url.length,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
   }
   movementMethod=android.text.method.LinkMovementMethod.getInstance()
   linksClickable=true
  }
  AlertDialog.Builder(this)
   .setTitle("Поддержи School Widget ⭐")
   .setView(message)
   .setPositiveButton("Поставил ⭐") { _, _ ->
    prefs.edit().putBoolean("github_star_prompt_shown",true).apply()
    Toast.makeText(this,"Спасибо за поддержку!",Toast.LENGTH_SHORT).show()
   }
   .setNegativeButton("Не поставлю") { _, _ ->
    prefs.edit().putBoolean("github_star_prompt_shown",true).apply()
   }
   .setOnCancelListener {
    prefs.edit().putBoolean("github_star_prompt_shown",true).apply()
   }
   .show()
 }
 private fun requestClockPermissionIfNeeded() {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
  val alarm = getSystemService(ALARM_SERVICE) as android.app.AlarmManager
  if (alarm.canScheduleExactAlarms()) return
  AlertDialog.Builder(this)
   .setTitle("Точное обновление часов")
   .setMessage("Чтобы время в виджете обновлялось каждую минуту, разреши School Widget доступ «Будильники и напоминания». Без него Android может задерживать обновление.")
   .setPositiveButton("Открыть настройки") { _, _ ->
    try { startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))) }
    catch (_: Exception) { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
   }
   .setNegativeButton("Позже", null)
   .show()
 }
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
 private fun keepDialogButtonsInline(dialog:AlertDialog,includeNeutral:Boolean=false) {
  val positive=dialog.getButton(AlertDialog.BUTTON_POSITIVE)
  val negative=dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
  val neutral=dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
  val parent=positive.parent as? android.widget.LinearLayout ?: return
  parent.orientation=android.widget.LinearLayout.HORIZONTAL
  val buttons=if(includeNeutral) listOf(neutral,negative,positive) else listOf(negative,positive)
  parent.gravity=Gravity.CENTER
  parent.setPadding(dp(4),0,dp(4),0)
  buttons.filter { it.visibility==android.view.View.VISIBLE }.forEach { button ->
   button.minWidth=0
   button.maxLines=1
   button.ellipsize=android.text.TextUtils.TruncateAt.END
   button.isAllCaps=false
   button.textSize=10.5f
   button.setPadding(dp(2),dp(4),dp(2),dp(4))
   val params=button.layoutParams as? android.widget.LinearLayout.LayoutParams
   if(params!=null) {
    params.width=0
    params.weight=1f
    params.height=dp(48)
    params.marginStart=dp(2)
    params.marginEnd=dp(2)
    button.layoutParams=params
   }
  }
 }
 private fun loadAppAppearance() {
  val p=getSharedPreferences("school_app_appearance",MODE_PRIVATE)
  appAccent=p.getInt("accent",0xFF9B83FF.toInt())
  appMaterialYou=p.getBoolean("material_you",false)
  appGlassOpacity=p.getInt("glass",42).coerceIn(15,85)
  glassEverywhereEnabled=p.getBoolean("glass_everywhere_enabled",true)
  appGlassEnabled=p.getBoolean("app_glass_enabled",true) && glassEverywhereEnabled
  appBackground=p.getInt("background",0).coerceIn(0,2)
  appCompact=p.getBoolean("compact",false)
  appCornerStyle=p.getInt("corners",1).coerceIn(0,2)
  appTextScale=((p.all["text_scale"] as? Number)?.toFloat() ?: 1.0f).coerceIn(0.9f,1.2f)
  if(p.all["text_scale"] !is Float) p.edit().putFloat("text_scale",appTextScale).apply()
  appAnimations=p.getBoolean("animations",true)
  winterTheme=p.getBoolean("winter_theme",true)
  winterSnowfallEnabled=p.getBoolean("winter_snowfall",true)
 }
 private fun systemMaterialAccent():Int {
  if(Build.VERSION.SDK_INT>=31) {
   val id=resources.getIdentifier("system_accent1_500","color","android")
   if(id!=0) return try { resources.getColor(id,theme) } catch(_:Exception) { appAccent }
  }
  return appAccent
 }
 private fun uiAccent()=if(winterTheme) 0xFF8DE8F4.toInt() else if(appMaterialYou) systemMaterialAccent() else appAccent
 private fun updateSystemBars() {
  val systemColor=if(winterTheme) 0xFF061523.toInt() else 0xFF101525.toInt()
  window.statusBarColor=systemColor
  window.navigationBarColor=systemColor
 }
 private fun appBackgroundColors()=if(winterTheme) intArrayOf(0xFF061523.toInt(),0xFF0B263B.toInt(),0xFF12364B.toInt()) else when(appBackground) {
  1 -> intArrayOf(0xFF081B27.toInt(),0xFF102C3A.toInt(),0xFF101C2B.toInt())
  2 -> intArrayOf(0xFF1A102B.toInt(),0xFF241638.toInt(),0xFF101525.toInt())
  else -> intArrayOf(0xFF101525.toInt(),0xFF17172A.toInt(),0xFF111827.toInt())
 }
 private fun decodeAppBackgroundPhoto():Bitmap? {
  val file=getFileStreamPath("app_background_photo.jpg")
  if(!file.isFile || file.length()<=0L) return null
  return try {
   val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
   BitmapFactory.decodeFile(file.absolutePath,bounds)
   if(bounds.outWidth<=0 || bounds.outHeight<=0) return null
   var sample=1
   while(bounds.outWidth/sample>1800 || bounds.outHeight/sample>1800) sample*=2
   BitmapFactory.decodeFile(file.absolutePath,BitmapFactory.Options().apply{
    inSampleSize=sample
    inPreferredConfig=Bitmap.Config.ARGB_8888
   })
  } catch(_:Exception) { null }
 }
 private fun saveAppBackgroundPhoto(uri:Uri) {
  val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
  val boundsStream=contentResolver.openInputStream(uri) ?: throw IllegalStateException("Не удалось открыть выбранное фото")
  boundsStream.use { BitmapFactory.decodeStream(it,null,bounds) }
  if(bounds.outWidth<=0 || bounds.outHeight<=0) throw IllegalArgumentException("Файл не является изображением")
  var sample=1
  while(bounds.outWidth/sample>2200 || bounds.outHeight/sample>2200) sample*=2
  val decoded=contentResolver.openInputStream(uri)?.use { input ->
   BitmapFactory.decodeStream(input,null,BitmapFactory.Options().apply{
    inSampleSize=sample
    inPreferredConfig=Bitmap.Config.ARGB_8888
   })
  } ?: throw IllegalStateException("Не удалось декодировать фото")
  var finalBitmap=decoded
  try {
   val orientation=try {
    contentResolver.openInputStream(uri)?.use{
     ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL)
    } ?: ExifInterface.ORIENTATION_NORMAL
   } catch(_:Exception) { ExifInterface.ORIENTATION_NORMAL }
   val rotation=when(orientation) {
    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
    else -> 0f
   }
   if(rotation!=0f) {
    val matrix=Matrix().apply{postRotate(rotation)}
    val rotated=Bitmap.createBitmap(decoded,0,0,decoded.width,decoded.height,matrix,true)
    if(rotated!==decoded) {
     decoded.recycle()
     finalBitmap=rotated
    }
   }
   openFileOutput("app_background_photo.jpg",MODE_PRIVATE).use{output->
    if(!finalBitmap.compress(Bitmap.CompressFormat.JPEG,88,output)) {
     throw IllegalStateException("Не удалось сохранить фото")
    }
   }
  } finally {
   if(!finalBitmap.isRecycled) finalBitmap.recycle()
   if(finalBitmap!==decoded && !decoded.isRecycled) decoded.recycle()
  }
  val displayed=decodeAppBackgroundPhoto()
  appBackgroundPhotoView?.setImageBitmap(displayed)
  appBackgroundPhotoView?.alpha=0.76f
  appBackgroundPhotoView?.visibility=if(displayed!=null) android.view.View.VISIBLE else android.view.View.GONE
  appBackgroundPhotoStatus?.text="Собственное фото установлено"
  appPhotoClearButton?.visibility=android.view.View.VISIBLE
 }
 private fun label(s:String,size:Float,color:Int,bold:Boolean=false)=TextView(this).apply { text=s;textSize=size*appTextScale;setTextColor(color);if(bold)setTypeface(null,android.graphics.Typeface.BOLD) }
 private fun beginWidgetVideoImport(uri:Uri,targetId:Int?) {
  val progress=ProgressDialog(this).apply {
   setTitle("Подготовка видео")
   setMessage("Извлекаем кадры для виджета…")
   setCancelable(false)
  }
  progress.show()
  val appContext=applicationContext
  Thread({
   try {
    val duration=WidgetVideoBackground.importVideo(appContext,uri,targetId)
    val prefs=if(targetId!=null) appContext.getSharedPreferences("school_widget_instance_$targetId",MODE_PRIVATE)
     else appContext.getSharedPreferences("school_widget_prefs",MODE_PRIVATE)
    val saved=prefs.edit()
     .putBoolean("widget_video_enabled",true)
     .putInt("widget_video_frame_count",WidgetVideoBackground.FRAME_COUNT)
     .putLong("widget_video_duration_ms",duration)
     .putBoolean("instance_configured",targetId!=null)
     .commit()
    if(!saved) throw IllegalStateException("Не удалось сохранить настройки видео")
    runOnUiThread {
     if(!isFinishing) {
      progress.dismiss()
      val seconds=String.format(Locale.getDefault(),"%.1f",duration/1000f)
      widgetVideoStatus?.text="Видео установлено · бесшумный цикл " + seconds + " с"
      widgetVideoClearButton?.visibility=android.view.View.VISIBLE
      ScheduleWidget.updateAll(this)
      Toast.makeText(this,"Видео сохранено и установлено на фон виджета",Toast.LENGTH_LONG).show()
     }
    }
   } catch(e:Exception) {
    runOnUiThread {
     if(!isFinishing) {
      progress.dismiss()
      Toast.makeText(this,"Не удалось обработать видео: " + (e.localizedMessage ?: "неподдерживаемый формат"),Toast.LENGTH_LONG).show()
     }
    }
   }
  },"SchoolWidgetVideoImport").start()
 }
 private fun glassBackground(fill:Int=0x26FFFFFF,radius:Float=20f):android.graphics.drawable.Drawable {
  val cornerFactor=when(appCornerStyle){0->0.72f;2->1.28f;else->1.0f}
  val actualRadius=dp((radius*cornerFactor).toInt()).toFloat()
  if(!appGlassEnabled) {
   val solid=if(winterTheme) 0xFF173448.toInt() else if(appBackground==1) 0xFF172A38.toInt() else if(appBackground==2) 0xFF291D3A.toInt() else 0xFF202638.toInt()
   return android.graphics.drawable.GradientDrawable().apply { setColor(solid); cornerRadius=actualRadius }
  }
  return LiquidGlassDrawable(fill,actualRadius,appGlassOpacity,uiAccent(),winterTheme)
 }
 private fun navigationGlassDrawable(radius:Float):android.graphics.drawable.Drawable {
  val accent=uiAccent()
  val backgroundColor=if(winterTheme) 0xFF0B263B.toInt() else when(appBackground) {
   1 -> 0xFF102C3A.toInt()
   2 -> 0xFF241638.toInt()
   else -> 0xFF17172A.toInt()
  }
  fun channel(a:Int,b:Int)=((a*0.48f)+(b*0.52f)).toInt().coerceIn(0,255)
  val tint=Color.rgb(channel(Color.red(backgroundColor),Color.red(accent)),channel(Color.green(backgroundColor),Color.green(accent)),channel(Color.blue(backgroundColor),Color.blue(accent)))
  return if(appGlassEnabled) {
   val alpha=(58+appGlassOpacity*0.58f).toInt().coerceIn(65,108)
   LiquidGlassDrawable(Color.argb(alpha,Color.red(tint),Color.green(tint),Color.blue(tint)),radius,appGlassOpacity,accent,false)
  } else GradientDrawable().apply {
   setColor(Color.argb(236,Color.red(tint),Color.green(tint),Color.blue(tint)))
   cornerRadius=radius
  }
 }
 private fun glassCard(radius:Float=22f)=LinearLayout(this).apply {
  orientation=LinearLayout.VERTICAL
  background=glassBackground(0x26FFFFFF,radius)
  elevation=dp(10).toFloat()
  clipToPadding=false
  clipChildren=false
  if(winterTheme && appGlassEnabled) foreground=WinterSnowCapDrawable(resources.displayMetrics.density,radius)
 }
 private fun glassButton(textValue:String,accent:Boolean=false):android.view.View = if(appGlassEnabled) LiquidGlassButton(this,textValue,accent,uiAccent(),winterTheme) else TextView(this).apply {
   text=textValue; textSize=13f; setTextColor(Color.WHITE); gravity=Gravity.CENTER; minHeight=dp(42); setPadding(dp(14),dp(8),dp(14),dp(8))
   background=GradientDrawable().apply { setColor(if(accent) 0xFF35465D.toInt() else 0xFF252D3D.toInt()); cornerRadius=dp(14).toFloat(); setStroke(dp(1),0xFF46536A.toInt()) }
  }
 private fun buildUi() {
  val root=LinearLayout(this).apply {
   orientation=LinearLayout.VERTICAL
   setPadding(dp(16),dp(12),dp(16),dp(12))
   background=null
   clipChildren=false
   clipToPadding=false
  }
  pageHost=FrameLayout(this).apply { clipChildren=false; clipToPadding=false }
  root.addView(pageHost,LinearLayout.LayoutParams(-1,0,1f))
  bottomBar=FrameLayout(this).apply {
   background=navigationGlassDrawable(dp(34).toFloat())
   elevation=dp(18).toFloat()
   setPadding(dp(5),dp(5),dp(5),dp(5))
   clipChildren=false
   clipToPadding=false
  }
  buildBottomNavigation()
  val bottomWrap=FrameLayout(this).apply { clipChildren=false; clipToPadding=false }
  ambientGlowView=AmbientGlowView(this,uiAccent()).apply { setActive(appAnimations) }
  bottomWrap.addView(GlassBackdropBlurView(this,pageHost,dp(78).toFloat()),FrameLayout.LayoutParams(-1,-1))
  bottomWrap.addView(ambientGlowView,FrameLayout.LayoutParams(-1,-1))
  bottomWrap.addView(bottomBar,FrameLayout.LayoutParams(-1,-1))
  root.addView(bottomWrap,LinearLayout.LayoutParams(-1,dp(78)).apply{
   topMargin=dp(-78)
   marginStart=dp(-6)
   marginEnd=dp(-6)
  })
  // Keep the navigation surface unobstructed so its glass rim and reflections stay visible.
  val shell=FrameLayout(this).apply { clipChildren=false; clipToPadding=false }
  liquidBackdropView=LiquidBackdropView(this,appBackgroundColors(),uiAccent()).apply {
   setActive(appAnimations)
  }
  shell.addView(liquidBackdropView,FrameLayout.LayoutParams(-1,-1))
  appBackgroundPhotoView=ImageView(this).apply {
   scaleType=ImageView.ScaleType.CENTER_CROP
   importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
   val photo=decodeAppBackgroundPhoto()
   if(photo!=null) {
    setImageBitmap(photo)
    alpha=0.76f
    visibility=android.view.View.VISIBLE
   } else visibility=android.view.View.GONE
  }
  shell.addView(appBackgroundPhotoView,FrameLayout.LayoutParams(-1,-1))
  shell.addView(root,FrameLayout.LayoutParams(-1,-1))
  snowfallView=WinterSnowfallView(this).apply {
   setSnowEnabled(winterTheme && winterSnowfallEnabled && appAnimations)
   elevation=dp(24).toFloat()
  }
  shell.addView(snowfallView,FrameLayout.LayoutParams(-1,-1))
  setContentView(shell)
  shell.setOnApplyWindowInsetsListener { _, insets ->
   val safe = if(Build.VERSION.SDK_INT>=30) insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()) else null
   val cutout = if(Build.VERSION.SDK_INT>=28) insets.displayCutout else null
   val leftInset = safe?.left ?: maxOf(insets.systemWindowInsetLeft, cutout?.safeInsetLeft ?: 0)
   val topInset = safe?.top ?: maxOf(insets.systemWindowInsetTop, cutout?.safeInsetTop ?: 0)
   val rightInset = safe?.right ?: maxOf(insets.systemWindowInsetRight, cutout?.safeInsetRight ?: 0)
   val bottomInset = safe?.bottom ?: maxOf(insets.systemWindowInsetBottom, cutout?.safeInsetBottom ?: 0)
   root.setPadding(dp(16)+leftInset,dp(12)+topInset,dp(16)+rightInset,dp(12)+bottomInset)
   insets
  }
  shell.requestApplyInsets()
  showTab(currentTab)
 }
 @SuppressLint("SetJavaScriptEnabled")
 private fun buildBottomNavigation() {
  bottomBar.removeAllViews()
  bottomBar.background=if(appGlassEnabled) null else GradientDrawable().apply { setColor(0xF21A2030.toInt()); cornerRadius=dp(22).toFloat(); setStroke(dp(1),0x553F4A61) }
  bottomBar.setPadding(0,0,0,0)
  bottomNavButtons.clear()
  bottomNavIcons.clear()
  bottomNavLabels.clear()

  val browser=WebView(this).apply {
   setBackgroundColor(Color.TRANSPARENT)
   setLayerType(android.view.View.LAYER_TYPE_HARDWARE,null)
   settings.javaScriptEnabled=true
   settings.domStorageEnabled=false
   settings.allowFileAccess=true
   settings.allowContentAccess=false
   settings.databaseEnabled=false
   settings.loadsImagesAutomatically=false
   settings.javaScriptCanOpenWindowsAutomatically=false
   isVerticalScrollBarEnabled=false
   isHorizontalScrollBarEnabled=false
   overScrollMode=android.view.View.OVER_SCROLL_NEVER
   webViewClient=object:WebViewClient(){
    override fun onPageFinished(view:WebView?,url:String?){
     bottomGlassReady=true
     syncBottomGlassSelection(currentTab,false)
     val accent=String.format(Locale.US,"#%06X",0xFFFFFF and uiAccent())
     evaluateJavascript("window.setGlassAccent && window.setGlassAccent('$accent');",null)
     applyBottomNavigationLabels(currentTab)
    }
   }
   webChromeClient=WebChromeClient()
   addJavascriptInterface(BottomGlassBridge(),"SchoolWidgetNav")
  }
  bottomGlassWebView=browser
  browser.visibility=if(appGlassEnabled) android.view.View.VISIBLE else android.view.View.GONE
  bottomBar.addView(browser,FrameLayout.LayoutParams(-1,-1))

  // Text and icons are native siblings above WebView. The Liquid Glass tab lens
  // clips its own HTML tab contents while moving; native labels remain crisp.
  val labels=LinearLayout(this).apply {
   orientation=LinearLayout.HORIZONTAL
   gravity=Gravity.CENTER
   setPadding(dp(8),dp(5),dp(8),dp(5))
   clipChildren=false
   clipToPadding=false
   isClickable=false
   isFocusable=false
  }
  bottomNavItems.forEach { (title,glyph) ->
   val item=LinearLayout(this).apply {
    orientation=LinearLayout.VERTICAL
    gravity=Gravity.CENTER
    isClickable=false
    isFocusable=false
    contentDescription=title
   }
   val icon=TextView(this).apply {
    text=glyph
    textSize=21f
    gravity=Gravity.CENTER
    setTextColor(Color.WHITE)
    includeFontPadding=false
    isClickable=false
    isFocusable=false
   }
   val caption=TextView(this).apply {
    text=title
    textSize=10.5f
    gravity=Gravity.CENTER
    setTextColor(Color.WHITE)
    setTypeface(typeface,android.graphics.Typeface.BOLD)
    includeFontPadding=false
    isClickable=false
    isFocusable=false
   }
   item.isClickable=true
    item.isFocusable=true
    item.setOnClickListener { val index=bottomNavButtons.indexOf(item); if(index>=0) showTab(index) }
    item.addView(icon,LinearLayout.LayoutParams(-2,dp(25)))
   item.addView(caption,LinearLayout.LayoutParams(-2,dp(16)))
   labels.addView(item,LinearLayout.LayoutParams(0,-1,1f))
   bottomNavButtons.add(item)
   bottomNavIcons.add(icon)
   bottomNavLabels.add(caption)
  }
  bottomBar.addView(labels,FrameLayout.LayoutParams(-1,-1))
  applyBottomNavigationLabels(currentTab)
  browser.loadUrl("file:///android_asset/bottom_navigation.html")
 }

 private fun applyBottomNavigationLabels(selectedTab:Int) {
  val accent=uiAccent()
  bottomNavButtons.forEachIndexed { index,item ->
   val selected=index==selectedTab
   item.isSelected=selected
   val color=if(selected) accent else Color.WHITE
   bottomNavIcons.getOrNull(index)?.setTextColor(color)
   bottomNavLabels.getOrNull(index)?.apply {
    setTextColor(color)
    alpha=if(selected) 1f else .96f
    setTypeface(if(selected) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL))
   }
  }
 }

 inner class BottomGlassBridge {
  @JavascriptInterface
  fun selectTab(index:Int) {
   runOnUiThread {
    val safe=index.coerceIn(0,bottomNavItems.lastIndex)
    if(currentTab!=safe) showTab(safe)
   }
  }
 }

 private fun syncBottomGlassSelection(index:Int,animate:Boolean) {
  val browser=bottomGlassWebView ?: return
  if(!bottomGlassReady) return
  val animationValue=if(animate) "true" else "false"
  browser.evaluateJavascript("window.setSelectedTab && window.setSelectedTab($index,$animationValue);",null)
 }

 private fun updateBottomNavigation(previousTab:Int,selectedTab:Int) {
  syncBottomGlassSelection(selectedTab,appAnimations && previousTab!=selectedTab)
  applyBottomNavigationLabels(selectedTab)
  val accent=String.format(Locale.US,"#%06X",0xFFFFFF and uiAccent())
  bottomGlassWebView?.evaluateJavascript("window.setGlassAccent && window.setGlassAccent('$accent');",null)
 }

 private fun showTab(tab:Int) {
  val previousTab=currentTab
  val nextTab=tab.coerceIn(0,4)
  currentTab=nextTab
  val page=when(currentTab) {
   1 -> buildWeeklyPage()
   2 -> buildWidgetPage()
   3 -> buildSettingsPage()
   4 -> buildCommutePage()
   else -> buildSchedulePage()
  }

  // Finish any interrupted transition before taking a fresh snapshot.
  // Otherwise the next snapshot can capture an older snapshot as well and
  // produce repeated/ghosted text inside the glass navigation while scrolling.
  activePageTransitionImage?.let { oldImage ->
   oldImage.animate().cancel()
   if(oldImage.parent===pageHost) pageHost.removeView(oldImage)
   oldImage.setImageDrawable(null)
  }
  activePageTransitionImage=null
  activePageTransitionBitmap?.let { oldBitmap ->
   if(!oldBitmap.isRecycled) oldBitmap.recycle()
  }
  activePageTransitionBitmap=null

  // Lightweight page transition: avoid drawing the entire previous screen
  // into a Bitmap on every tab tap (this caused frame drops on mid-range devices).
  val oldChildren=(0 until pageHost.childCount).map { pageHost.getChildAt(it) }
  oldChildren.forEach { old ->
   old.animate().cancel()
   old.clearAnimation()
   old.setLayerType(android.view.View.LAYER_TYPE_NONE,null)
  }
  pageHost.removeAllViews()

  page.alpha=if(appAnimations) 0.96f else 1f
  page.translationX=if(appAnimations) dp(if(nextTab>=previousTab) 10 else -10).toFloat() else 0f
  page.translationY=0f
  page.scaleX=1f
  page.scaleY=1f
  page.setLayerType(if(appAnimations) android.view.View.LAYER_TYPE_HARDWARE else android.view.View.LAYER_TYPE_NONE,null)
  pageHost.addView(page,FrameLayout.LayoutParams(-1,-1))

  if(appAnimations) {
   page.animate().cancel()
   page.animate()
    .alpha(1f)
    .translationX(0f)
    .setDuration(210L)
    .setInterpolator(android.view.animation.PathInterpolator(0.20f,0.70f,0.25f,1f))
    .withEndAction { page.setLayerType(android.view.View.LAYER_TYPE_NONE,null) }
    .start()
  }

  updateBottomNavigation(previousTab,currentTab)
 }
 private fun pageHeader(kicker:String,title:String,subtitle:String):LinearLayout {
  val header=glassCard(27f).apply{
   setPadding(dp(19),dp(18),dp(19),dp(18))
   background=glassBackground(if(winterTheme) 0x6647B9D2 else 0x552B2B66,27f)
  }
  val kickerView=label(if(winterTheme) "❄  ЗИМНИЙ СЕЗОН  ·  "+kicker.uppercase()+"  ❄" else kicker.uppercase(),10f,if(winterTheme) 0xFFBDEEFF.toInt() else 0xFFBDB0FF.toInt(),true)
  val titleView=label((if(winterTheme) "❄  " else "")+title,27f,Color.WHITE,true)
  val subtitleView=label(subtitle,12f,0xFFD0D5E4.toInt())
  header.addView(kickerView)
  header.addView(titleView,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(6)})
  header.addView(subtitleView,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(5)})
  animateEntrance(kickerView,0,320)
  animateEntrance(titleView,1,360)
  animateEntrance(subtitleView,2,380)
  return header
 }
 private fun dayDateNumber(day:Int):Int {
  val c=Calendar.getInstance()
  val mondayOffset=(c.get(Calendar.DAY_OF_WEEK)+5)%7
  c.add(Calendar.DAY_OF_MONTH,-mondayOffset+(day-1)+(if(collegeMode) collegeWeekOffset*7 else 0))
  return c.get(Calendar.DAY_OF_MONTH)
 }
 private fun animateEntrance(view:android.view.View,index:Int=0,duration:Long=260) {
  if(!appAnimations) return
  view.alpha=0f
  view.translationY=dp(9).toFloat()
  view.scaleX=0.985f
  view.scaleY=0.985f
  view.post {
   view.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
    .setStartDelay((index*32L).coerceAtMost(192L))
    .setDuration(duration)
    .setInterpolator(android.view.animation.DecelerateInterpolator(1.35f))
    .start()
  }
 }
 private fun todayIndex():Int {
  val day=Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
  return if(day==Calendar.SUNDAY) 7 else day-1
 }
 private fun weekMatches(lesson:Lesson):Boolean = true

 private fun lessonsForDay(day:Int, includeCancelled:Boolean=true):List<Lesson> =
  data[day].orEmpty().filter { weekMatches(it) && (includeCancelled || it.status!="cancelled") }

 private fun buildTodayCenterCard():android.view.View {
  val now=Calendar.getInstance()
  val day=todayIndex()
  val lessons=lessonsForDay(day,false)
  val onHoliday=HolidayStore.isHoliday(this)
  val cancelledCount=data[day].orEmpty().count{weekMatches(it) && it.status=="cancelled"}
  val currentMinutes=now.get(Calendar.HOUR_OF_DAY)*60+now.get(Calendar.MINUTE)
  val nextLesson=lessons.firstOrNull { lesson ->
   if(lesson.start.isBlank()) false else {
    val parts=lesson.start.split(":")
    parts.size==2 && (parts[0].toIntOrNull() ?: 0)*60+(parts[1].toIntOrNull() ?: 0)>currentMinutes
   }
  }
  val date=SimpleDateFormat("EEEE, d MMMM",Locale("ru")).format(now.time)
   .replaceFirstChar { if(it.isLowerCase()) it.titlecase(Locale("ru")) else it.toString() }
  val card=glassCard(17f).apply {
   orientation=LinearLayout.VERTICAL
   setPadding(dp(11),dp(7),dp(11),dp(7))
   background=android.graphics.drawable.GradientDrawable(
    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
    if(winterTheme) intArrayOf(0xFF17445A.toInt(),0xFF10283F.toInt()) else intArrayOf(0xFF29264A.toInt(),0xFF1B243B.toInt())
   ).apply { cornerRadius=dp(17).toFloat(); setStroke(dp(1),if(winterTheme) 0x667CCFEA else 0x445F68A0) }
  }
  val status=when {
   onHoliday -> "❄ Каникулы · ${HolidayStore.rangeLabel(this)}"
   lessons.isEmpty() && cancelledCount>0 -> "Все уроки отменены"
   lessons.isEmpty() -> "Занятий сегодня нет"
   nextLesson!=null -> "Далее: ${nextLesson.subject} · ${nextLesson.start}"
   else -> "Все уроки завершены"
  }
  card.addView(label(if(onHoliday) "$date  ·  КАНИКУЛЫ" else "$date  ·  ${lessons.size} активных"+(if(cancelledCount>0) " · $cancelledCount отменён" else ""),13f,Color.WHITE,true))
  card.addView(label(status,10f,0xFFD0D5E4.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(1)})
  lessonProgressBar=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{
   max=100;progress=0
   if(Build.VERSION.SDK_INT>=21){progressTintList=android.content.res.ColorStateList.valueOf(if(winterTheme) 0xFF8DE8F4.toInt() else appAccent);progressBackgroundTintList=android.content.res.ColorStateList.valueOf(0x55FFFFFF)}
  }
  card.addView(lessonProgressBar,LinearLayout.LayoutParams(-1,dp(3)).apply{topMargin=dp(4)})
  if(onHoliday) lessonProgressBar?.visibility=android.view.View.GONE
  morningTimerView=label("",10f,Color.WHITE,true).apply{maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END;setPadding(dp(6),dp(3),dp(6),dp(3))}
  card.addView(morningTimerView,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(2)})
  updateMorningTimer()
  return card
 }
 private fun updateMorningTimer(){
  if(HolidayStore.isHoliday(this)) {
   lessonProgressBar?.progress=0
   morningTimerView?.text="❄  Каникулы · уроков нет до ${HolidayStore.formatDate(HolidayStore.endDate(this))}"
   return
  }
  val now=Calendar.getInstance()
  val day=todayIndex()
  val lessons=lessonsForDay(day,false).filter{valid(it.start)&&valid(it.end)}.sortedBy{it.start}
  val current=now.get(Calendar.HOUR_OF_DAY)*60+now.get(Calendar.MINUTE)
  val first=lessons.firstOrNull()
  val active=lessons.firstOrNull{current>=timeToMinutes(it.start)&&current<timeToMinutes(it.end)}
  val progress=active?.let{val start=timeToMinutes(it.start);val end=timeToMinutes(it.end);(((current-start).toFloat()/(end-start).coerceAtLeast(1))*100f).toInt().coerceIn(0,100)} ?: 0
  lessonProgressBar?.progress=progress
  val morningMinutes=getSharedPreferences("school_commute_prefs",MODE_PRIVATE).getString("morning_minutes","")?.toIntOrNull()?.coerceIn(0,300) ?: 0
  morningTimerView?.text=when{
   first==null && data[day].orEmpty().any{weekMatches(it) && it.status=="cancelled"} -> "❌  Сегодня все уроки отменены"
   first==null -> "☀  Утренний таймер · добавь время первого урока"
   current<timeToMinutes(first.start) -> {
    val lessonStart=timeToMinutes(first.start)
    val leaveAt=(lessonStart-morningMinutes).coerceAtLeast(0)
    val secondsToLesson=(lessonStart-current)*60-now.get(Calendar.SECOND)
    val timeLeft="%02d:%02d:%02d".format(Locale.US,secondsToLesson/3600,(secondsToLesson%3600)/60,secondsToLesson%60)
    if(morningMinutes>0) {
     val leaveText="%02d:%02d".format(Locale.US,leaveAt/60,leaveAt%60)
     if(current<leaveAt) "☀  Выйти из дома до $leaveText · через %02d:%02d".format(Locale.US,(leaveAt-current)/60,(leaveAt-current)%60)
     else "☀  Пора выходить · до урока $timeLeft"
    } else "☀  До первого урока  $timeLeft"
   }
   active!=null -> "✦  Сейчас идёт: ${active.subject}"
   else -> "☀  Учебный день уже начался"
  }
  updateCommuteProgress()
 }
 private fun updateCommuteProgress(){
  val label=commuteProgressLabel ?: return
  val bar=commuteProgressBar ?: return
  val card=commuteProgressCard ?: return
  val prefs=getSharedPreferences("school_commute_prefs",MODE_PRIVATE)
  if(!prefs.getBoolean("auto_after_last_lesson",true)){
   card.visibility=android.view.View.GONE
   return
  }
  val day=todayIndex()
  val lessons=lessonsForDay(day,false).filter{valid(it.start)&&valid(it.end)}
  val lastEnd=lessons.maxOfOrNull{timeToMinutes(it.end)}
  if(lastEnd==null){
   card.visibility=android.view.View.VISIBLE
   label.text="Добавь время последнего урока, чтобы видеть прогресс"
   bar.progress=0
   return
  }
  val mode=prefs.getString("travel_mode","Пешком") ?: "Пешком"
  fun minutes(key:String,fallback:Int):Int =
   prefs.getString(key,null)?.toIntOrNull()?.coerceIn(0,300) ?: fallback
  val total=when(mode){
   "Автобус"->minutes("bus_walk_minutes",5)+minutes("bus_wait_minutes",7)+minutes("bus_ride_minutes",18)+minutes("bus_final_walk_minutes",4)
   "Другой транспорт"->minutes("other_minutes",12)
   else->minutes("walk_home_minutes",15)
  }.coerceAtLeast(1)
  val now=Calendar.getInstance()
  val nowMinutes=now.get(Calendar.HOUR_OF_DAY)*60+now.get(Calendar.MINUTE)
  val elapsed=nowMinutes-lastEnd
  if(elapsed<0 || elapsed>=total){
   card.visibility=android.view.View.GONE
   return
  }
  val percent=(elapsed*100/total).coerceIn(0,100)
  val arrival=Calendar.getInstance().apply{
   set(Calendar.HOUR_OF_DAY,((lastEnd+total)/60)%24)
   set(Calendar.MINUTE,(lastEnd+total)%60)
   set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0)
  }
  val stage=when(mode){
   "Автобус"->{
    val walk=minutes("bus_walk_minutes",5)
    val wait=minutes("bus_wait_minutes",7)
    val ride=minutes("bus_ride_minutes",18)
    val finalWalk=minutes("bus_final_walk_minutes",4)
    when{
     elapsed<walk -> "Пешком до остановки"
     elapsed<walk+wait -> "Ожидание автобуса"
     elapsed<walk+wait+ride -> "На автобусе"
     elapsed<walk+wait+ride+finalWalk -> "Последний участок пешком"
     else -> "Почти дома"
    }
   }
   "Другой транспорт"->"В пути домой"
   else->"Идёшь домой"
  }
  val arrivalText=SimpleDateFormat("HH:mm",Locale.US).format(arrival.time)
  label.text="$stage · $percent% · прибытие около $arrivalText"
  bar.progress=percent
  card.visibility=android.view.View.VISIBLE
 }
 private fun timeToMinutes(value:String):Int{
  val p=value.split(":")
  return (p.getOrNull(0)?.toIntOrNull()?:0)*60+(p.getOrNull(1)?.toIntOrNull()?:0)
 }
 private fun buildPlannerShortcutCard():android.view.View {
  val card=LinearLayout(this).apply { 
   orientation=LinearLayout.HORIZONTAL
   gravity=Gravity.CENTER_VERTICAL
   setPadding(dp(15),dp(11),dp(13),dp(11))
   background=glassBackground(0x3DFFFFFF,21f)
   elevation=dp(8).toFloat()
   isClickable=true
   isFocusable=true
   foreground=android.graphics.drawable.RippleDrawable(
    android.content.res.ColorStateList.valueOf(0x33FFFFFF),null,null
   )
   setOnClickListener { startActivity(Intent(this@MainActivity,PlannerActivity::class.java)) }
  }
  val icon=FrameLayout(this).apply {
   background=android.graphics.drawable.GradientDrawable(
    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
    intArrayOf(0xAA9B83FF.toInt(),0x7753B7E8)
   ).apply { cornerRadius=dp(16).toFloat();setStroke(dp(1),0x99FFFFFF.toInt()) }
   addView(label("✦",23f,Color.WHITE,true).apply{gravity=Gravity.CENTER},
    FrameLayout.LayoutParams(dp(48),dp(48),Gravity.CENTER))
  }
  card.addView(icon,LinearLayout.LayoutParams(dp(48),dp(48)))
  val copy=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
  copy.addView(label("Учебный планер",15f,Color.WHITE,true))
  copy.addView(label("Домашка, уведомления и быстрые заметки",10f,0xFFD0D5E4.toInt()),
   LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(4)})
  card.addView(copy,LinearLayout.LayoutParams(0,-2,1f).apply{marginStart=dp(12)})
  card.addView(label("ОТКРЫТЬ  ›",10f,0xFFD5CBFF.toInt(),true))
  if(appAnimations) {
   card.alpha=0f
   card.translationY=dp(7).toFloat()
   card.post { card.animate().alpha(1f).translationY(0f).setDuration(320)
    .setInterpolator(android.view.animation.DecelerateInterpolator(1.3f)).start() }
  }
  return card
 }
 private fun buildSchedulePage():android.view.View {
  val page=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
  val top=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(4),dp(1),dp(2),dp(5))}
  val title=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
  title.addView(label(if(collegeMode) "РАСПИСАНИЕ КОЛЛЕДЖА" else "SCHOOL WIDGET  •  УРОКИ",9f,if(winterTheme) 0xFFBDEEFF.toInt() else 0xFFBDB0FF.toInt(),true))
  title.addView(label(if(collegeMode) "Моё расписание" else "Мои уроки",21f,Color.WHITE,true),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(1)})
  top.addView(title,LinearLayout.LayoutParams(0,-2,1f))
  top.addView(glassButton("⋯").apply{minimumWidth=dp(42);setOnClickListener{showScheduleToolsDialog()}},LinearLayout.LayoutParams(dp(46),dp(38)))
  page.addView(top,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(4)})
  if(HolidayStore.isHoliday(this)) {
   val holidayBanner=glassCard(19f).apply {
    orientation=LinearLayout.VERTICAL
    setPadding(dp(14),dp(10),dp(14),dp(10))
    isClickable=true
    isFocusable=true
    setOnClickListener{showHolidaySettingsDialog()}
    addView(label("❄  КАНИКУЛЫ",14f,0xFFFFE7A8.toInt(),true))
    addView(label("${HolidayStore.rangeLabel(this@MainActivity)} · расписание сохранено",10f,0xFFE2E9F8.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(3)})
   }
   page.addView(holidayBanner,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(7)})
  }
  if(collegeMode) page.addView(buildCollegeWeekControls(),LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(5)})
  page.addView(buildTodayCenterCard(),LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(6)})
  dayBar=buildDayNavigation()
  page.addView(dayBar,LinearLayout.LayoutParams(-1,dp(62)))
  info=label("",10f,uiAccent(),true).apply{setPadding(dp(4),dp(2),dp(4),dp(3))}
  page.addView(info,LinearLayout.LayoutParams(-1,dp(22)))
  val actions=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  actions.addView(glassButton("+ Урок",true).apply{setOnClickListener{if(collegeMode) addCollegePair() else addLesson()}},LinearLayout.LayoutParams(0,dp(40),1f).apply{marginEnd=dp(5)})
  actions.addView(glassButton("＋ ДЗ",true).apply{setOnClickListener{startActivity(Intent(this@MainActivity,PlannerActivity::class.java).putExtra("quick_add_task",true))}},LinearLayout.LayoutParams(0,dp(40),1f).apply{marginEnd=dp(5)})
  actions.addView(glassButton("Ещё").apply{setOnClickListener{showScheduleToolsDialog()}},LinearLayout.LayoutParams(0,dp(40),0.72f))
  page.addView(actions,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(5)})
  // The bottom navigation overlays the page by design. Keep enough scrollable
  // space after the last lesson so it can always be moved fully above the nav.
  val scroll=object:ScrollView(this@MainActivity) {
   private val dragSlop=android.view.ViewConfiguration.get(this@MainActivity).scaledTouchSlop
   private var downX=0f
   private var downY=0f

   override fun onInterceptTouchEvent(event:android.view.MotionEvent):Boolean {
    val interceptedByScroll=super.onInterceptTouchEvent(event)
    if(interceptedByScroll) return true

    when(event.actionMasked) {
     android.view.MotionEvent.ACTION_DOWN -> {
      downX=event.x
      downY=event.y
     }
     android.view.MotionEvent.ACTION_MOVE -> {
      val dx=kotlin.math.abs(event.x-downX)
      val dy=kotlin.math.abs(event.y-downY)
      // Lesson cards are clickable and draggable, so explicitly give a clear
      // vertical swipe to the list as soon as it passes Android's touch slop.
      if(dy>dragSlop && dy>dx*1.15f) {
       parent?.requestDisallowInterceptTouchEvent(true)
       return true
      }
     }
     android.view.MotionEvent.ACTION_UP,
     android.view.MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
    }
    return false
   }
  }.apply{
   clipToPadding=false
   isFillViewport=false
   isNestedScrollingEnabled=false
   isVerticalScrollBarEnabled=false
   overScrollMode=android.view.View.OVER_SCROLL_IF_CONTENT_SCROLLS
   setPadding(0,0,0,dp(104))
  }
  list=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(0,dp(1),0,dp(8));layoutTransition=null}
  scroll.addView(list,android.view.ViewGroup.LayoutParams(-1,-2))
  page.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
  render()
  return page
 }
 private fun showScheduleToolsDialog(){
  val options=arrayOf("Звонки школы · настроить","Шаблоны звонков","Фото: распознать предметы и звонки","Фото: распознать только звонки","Копировать занятия этого дня","📚 Учебный планер · домашка и заметки")
  AlertDialog.Builder(this).setTitle("Инструменты расписания")
   .setItems(options){_,which->when(which){
    0->showSchoolBellSettings()
    1->showBellTemplatesDialog()
    2->chooseOcrImage(OCR_SCHEDULE_REQUEST)
    3->chooseOcrImage(OCR_BELLS_REQUEST)
    4->copyDayDialog()
    5->startActivity(Intent(this,PlannerActivity::class.java))
   }}.setNegativeButton("Закрыть",null).show()
 }

 private fun addWidgetToHomeScreen() {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
   AlertDialog.Builder(this)
    .setTitle("Добавление виджета")
    .setMessage("Зажми пустое место на рабочем экране телефона, выбери «Виджеты» и перетащи School Widget на экран.")
    .setPositiveButton("Понятно",null)
    .show()
   return
  }
  try {
   val manager= getSystemService(AppWidgetManager::class.java)
   val provider=ComponentName(this,ScheduleWidget::class.java)
   if (manager == null || !manager.isRequestPinAppWidgetSupported) {
    AlertDialog.Builder(this)
     .setTitle("Добавление виджета")
     .setMessage("Твой рабочий стол не поддерживает быстрое добавление. Зажми пустое место на главном экране → «Виджеты» → School Widget и перетащи виджет на экран.")
     .setPositiveButton("Понятно",null)
     .show()
    return
   }
   val accepted=manager.requestPinAppWidget(provider,null,null)
   if (!accepted) {
    Toast.makeText(this,"Открой список виджетов и добавь School Widget вручную",Toast.LENGTH_LONG).show()
   }
  } catch (_:Exception) {
   Toast.makeText(this,"Не удалось открыть добавление виджета. Добавь его через меню «Виджеты» рабочего стола.",Toast.LENGTH_LONG).show()
  }
 }
 private fun buildWeeklyPage():android.view.View {
  val page=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
  page.addView(pageHeader("ТВОЯ НЕДЕЛЯ","Обзор","Коротко о нагрузке и свободном времени"),LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(14)})
  val scroll=ScrollView(this).apply{clipToPadding=false}
  val content=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
  val names=listOf("Пн","Вт","Ср","Чт","Пт","Сб","Вс")
  val weekLessons=(1..7).associateWith{day->lessonsForDay(day,false)}
  val counts=(1..7).map{weekLessons[it].orEmpty().size}
  val total=counts.sum()
  val totalMinutes=(1..7).sumOf{day->weekLessons[day].orEmpty().sumOf{lesson->
   if(lesson.start.isBlank() || lesson.end.isBlank()) 0 else {
    val start=lesson.start.split(":").let{it[0].toInt()*60+it[1].toInt()}
    val end=lesson.end.split(":").let{it[0].toInt()*60+it[1].toInt()}
    (end-start).coerceAtLeast(0)
   }
  }}
  val freeDays=names.filterIndexed{index,_->counts[index]==0}
  val busiest=counts.maxOrNull() ?: 0
  val busiestNames=if(busiest==0) "—" else names.filterIndexed{index,_->counts[index]==busiest}.joinToString(", ")
  val stats=glassCard(23f).apply{setPadding(dp(16),dp(15),dp(16),dp(15))}
  val metrics=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  fun metric(value:String,caption:String):LinearLayout {
   val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;background=glassBackground(0x2EFFFFFF,16f);setPadding(dp(10),dp(12),dp(7),dp(12))}
   box.addView(label(value,19f,Color.WHITE,true))
   box.addView(label(caption,10f,0xFFBBC3D5.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(3)})
   return box
  }
  metrics.addView(metric(total.toString(),"занятий"),LinearLayout.LayoutParams(0,-2,1f).apply{marginEnd=dp(6)})
  metrics.addView(metric("${totalMinutes/60}ч ${totalMinutes%60}м","учёбы"),LinearLayout.LayoutParams(0,-2,1f).apply{marginEnd=dp(6)})
  metrics.addView(metric(busiest.toString(),"макс. за день"),LinearLayout.LayoutParams(0,-2,1f))
  stats.addView(metrics)
  content.addView(stats,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})
  val chart=glassCard(23f).apply{setPadding(dp(17),dp(16),dp(17),dp(16))}
  chart.addView(label("ЗАНЯТИЯ ПО ДНЯМ",11f,0xFFBDB0FF.toInt(),true))
  val maxCount=counts.maxOrNull()?.coerceAtLeast(1) ?: 1
  names.forEachIndexed{index,name->
   val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
   row.addView(label(name,12f,Color.WHITE,true),LinearLayout.LayoutParams(dp(28),-2))
   val track=FrameLayout(this).apply{background=glassBackground(0x33FFFFFF,9f);clipToOutline=true}
   val fill=android.view.View(this).apply{background=android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf(appAccent,0xFF55BCEB.toInt())).apply{cornerRadius=dp(9).toFloat()}}
   track.addView(fill,FrameLayout.LayoutParams(0,dp(9),Gravity.START or Gravity.CENTER_VERTICAL))
   track.post{fill.layoutParams=FrameLayout.LayoutParams((track.width*counts[index].toFloat()/maxCount).toInt(),dp(9),Gravity.START or Gravity.CENTER_VERTICAL)}
   row.addView(track,LinearLayout.LayoutParams(0,dp(20),1f).apply{marginStart=dp(9);marginEnd=dp(9)})
   row.addView(label(counts[index].toString(),12f,0xFFE0E4F0.toInt(),true),LinearLayout.LayoutParams(dp(18),-2))
   chart.addView(row,LinearLayout.LayoutParams(-1,dp(32)))
  }
  content.addView(chart,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})
  val free=glassCard(20f).apply{setPadding(dp(16),dp(15),dp(16),dp(15))}
  free.addView(label(if(freeDays.isEmpty())"На этой неделе свободных дней нет" else "Свободные дни: "+freeDays.joinToString(", "),14f,Color.WHITE,true))
  free.addView(label("Самые загруженные дни: $busiestNames",11f,0xFFB7C0D3.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(6)})
  content.addView(free,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})
  val quick=glassButton("＋  Добавить занятие",true).apply{setOnClickListener{selectedDay=1;showTab(0);addLesson()}}
  content.addView(quick,LinearLayout.LayoutParams(-1,dp(52)).apply{bottomMargin=dp(8)})
  scroll.addView(content)
  page.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
  return page
 }
 private fun buildWidgetPage():android.view.View {
  val page=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
  page.addView(pageHeader("ПЕРСОНАЛИЗАЦИЯ","Твой виджет","Настрой внешний вид расписания на главном экране"),LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(14)})
  val scroll=ScrollView(this)
  val content=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
  val preview=glassCard(25f).apply{setPadding(dp(18),dp(18),dp(18),dp(18))}
  preview.addView(label("ПРЕДПРОСМОТР",10f,0xFFC9BEFF.toInt(),true))
  val sample=LinearLayout(this).apply{
   orientation=LinearLayout.VERTICAL
   setPadding(dp(17),dp(16),dp(17),dp(16))
   background=glassBackground(if(winterTheme) 0x6647B9D2 else 0x552B2B66,21f)
   elevation=dp(10).toFloat()
  }
  val previewSchedule=if(collegeMode) CollegeScheduleStore.load(this,collegeWeekKey()) else ScheduleStore.load(this)
  val previewDay=todayIndex()
  val previewLessons=previewSchedule[previewDay].orEmpty().filter{weekMatches(it)}
  sample.addView(label("●  SCHOOL WIDGET",10f,Color.WHITE,true))
  sample.addView(label("Твоё расписание · ${days.getOrElse(previewDay-1){ "сегодня" }}",17f,Color.WHITE,true),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12)})
  if(previewLessons.isEmpty()) {
   sample.addView(label("На этот день пока нет занятий",13f,0xFFE9E9F5.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(6)})
   sample.addView(label("Выбери другой день или добавь уроки",11f,0xFFD0D5E4.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(4)})
  } else {
   previewLessons.take(5).forEachIndexed { index, lesson ->
    val details=buildString {
     append(lesson.subject)
     if(lesson.start.isNotBlank() || lesson.end.isNotBlank()) append("  ·  ").append(lesson.start).append("–").append(lesson.end)
     if(lesson.status=="cancelled") append("  ·  ❌ ОТМЕНЁН")
     else if(lesson.cabinet.isNotBlank()) append(if(lesson.status=="room_changed") "  ·  ↗ новый каб. " else "  ·  каб. ").append(lesson.cabinet)
     if(lesson.statusNote.isNotBlank()) append("  ·  ").append(lesson.statusNote)
    }
    sample.addView(label("${index+1}. $details",12f,0xFFF0F1FA.toInt(),index==0),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(if(index==0)8 else 5)})
   }
   if(previewLessons.size>5) sample.addView(label("И ещё ${previewLessons.size-5} занятий…",10f,0xFFD0D5E4.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(5)})
  }
  preview.addView(sample,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12)})
  content.addView(preview,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})
  val addToHome=glassButton("＋  Добавить на рабочий экран",true).apply{setOnClickListener{addWidgetToHomeScreen()}}
  content.addView(addToHome,LinearLayout.LayoutParams(-1,dp(54)).apply{bottomMargin=dp(10)})
  val customize=glassButton("◈  Настроить виджет").apply{setOnClickListener{showWidgetSettings()}}
  content.addView(customize,LinearLayout.LayoutParams(-1,dp(52)).apply{bottomMargin=dp(10)})
  val note=glassCard(20f).apply{setPadding(dp(16),dp(15),dp(16),dp(15))}
  note.addView(label("КАК ДОБАВИТЬ НА ЭКРАН",10f,0xFFC9BEFF.toInt(),true))
  note.addView(label("Зажми пустое место на рабочем столе телефона, открой «Виджеты» и выбери School Widget.",13f,0xFFE0E3EF.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(7)})
  content.addView(note)
  scroll.addView(content)
  page.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
  return page
 }
 private fun buildCommutePage():android.view.View {
  val page=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
  page.addView(pageHeader("SCHOOL WIDGET  •  МАРШРУТЫ","Дорога","Путь до школы и обратно"),LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})
  val scroll=ScrollView(this).apply{clipToPadding=false}
  val content=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
  val prefs=getSharedPreferences("school_commute_prefs",MODE_PRIVATE)
  fun field(title:String,key:String,hint:String):EditText {
   val block=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
   block.addView(label(title,12f,0xFFC9BEFF.toInt(),true))
   val input=EditText(this).apply{
    setText(prefs.getString(key,"") ?: "")
    this.hint=hint
    setHintTextColor(0xFF8993AA.toInt())
    setTextColor(Color.WHITE)
    textSize=14f
    setSingleLine(true)
    setPadding(dp(13),dp(11),dp(13),dp(11))
    background=glassBackground(0x33FFFFFF,14f)
    inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
   }
   block.addView(input,LinearLayout.LayoutParams(-1,dp(50)).apply{topMargin=dp(6)})
   content.addView(block,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(13)})
   return input
  }
  val intro=glassCard(20f).apply{setPadding(dp(15),dp(14),dp(15),dp(14))}
  intro.addView(label("🚌  ТВОЙ МАРШРУТ",11f,0xFFBDB0FF.toInt(),true))
  intro.addView(label("Сначала укажи город и основные точки. Адреса сохраняются только на этом устройстве и пока никуда не отправляются.",13f,0xFFE0E3EF.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(7)})
  content.addView(intro,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(14)})
  val city=field("ГОРОД","city","Например, Казань")
  val home=field("ДОМ","home","Улица и номер дома")
  val school=field("ШКОЛА","school","Адрес школы")
  val toSchool=field("ОСТАНОВКА ПО ДОРОГЕ В ШКОЛУ","stop_to_school","Название или адрес остановки")
  val toHome=field("ОСТАНОВКА ПО ДОРОГЕ ДОМОЙ (НЕОБЯЗАТЕЛЬНО)","stop_to_home","Название или адрес остановки")
  content.addView(label("КАК ТЫ ДОБИРАЕШЬСЯ ДОМОЙ",10f,0xFFC9BEFF.toInt(),true).apply{setPadding(dp(2),dp(2),0,dp(7))})
  val transportOptions=listOf("Пешком","Автобус","Другой транспорт")
  val transport=Spinner(this).apply{
   adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_item,transportOptions).also{it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)}
   setSelection(transportOptions.indexOf(prefs.getString("travel_mode","Пешком")).coerceAtLeast(0))
   background=glassBackground(0x33FFFFFF,14f)
  }
  content.addView(transport,LinearLayout.LayoutParams(-1,dp(50)).apply{bottomMargin=dp(12)})
  val morningMinutes=field("ВРЕМЯ ДО ШКОЛЫ УТРОМ, МИН","morning_minutes","Например, 25")
  val busNumber=field("НОМЕР АВТОБУСА (НЕОБЯЗАТЕЛЬНО)","bus_number","Например, 12 — можно оставить пустым")
  val walkHome=field("СКОЛЬКО МИНУТ ИДТИ ДОМОЙ ПЕШКОМ","walk_home_minutes","Например, 15")
  val busWalk=field("ПЕШКОМ ДО ОСТАНОВКИ, МИН","bus_walk_minutes","Например, 5")
  val busWait=field("ОЖИДАНИЕ АВТОБУСА, МИН","bus_wait_minutes","Например, 7")
  val busRide=field("ПОЕЗДКА НА АВТОБУСЕ, МИН","bus_ride_minutes","Например, 18")
  val busFinalWalk=field("ОТ ОСТАНОВКИ ДО ДОМА, МИН","bus_final_walk_minutes","Например, 4")
  val otherMinutes=field("ВРЕМЯ В ПУТИ НА ДРУГОМ ТРАНСПОРТЕ, МИН","other_minutes","Например, 12")
  fun showField(input:EditText,visible:Boolean) {
   (input.parent as? android.view.View)?.visibility=if(visible) android.view.View.VISIBLE else android.view.View.GONE
  }
  fun updateTransportFields(mode:String) {
   val walking=mode=="Пешком"
   val bus=mode=="Автобус"
   showField(toSchool,bus)
   showField(toHome,bus)
   showField(busNumber,bus)
   showField(walkHome,walking)
   showField(busWalk,bus)
   showField(busWait,bus)
   showField(busRide,bus)
   showField(busFinalWalk,bus)
   showField(otherMinutes,mode=="Другой транспорт")
  }
  transport.onItemSelectedListener=object:android.widget.AdapterView.OnItemSelectedListener {
   override fun onNothingSelected(parent:android.widget.AdapterView<*>?) {}
   override fun onItemSelected(parent:android.widget.AdapterView<*>?,view:android.view.View?,position:Int,id:Long) {
    updateTransportFields(transportOptions.getOrElse(position){"Пешком"})
   }
  }
  updateTransportFields(transport.selectedItem?.toString() ?: "Пешком")
  val auto=GlassControls.switch(this, uiAccent()).apply{
   text="Автоматически показывать дорогу после последнего урока"
   setTextColor(Color.WHITE)
   textSize=13f
   isChecked=prefs.getBoolean("auto_after_last_lesson",true)
  }
  val autoCard=glassCard(18f).apply{setPadding(dp(13),dp(11),dp(13),dp(11));addView(auto)}
  content.addView(autoCard,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})
  val save=glassButton("Сохранить маршрут",true).apply{
   setOnClickListener{
    prefs.edit()
     .putString("city",city.text.toString().trim())
     .putString("home",home.text.toString().trim())
     .putString("school",school.text.toString().trim())
     .putString("stop_to_school",toSchool.text.toString().trim())
     .putString("stop_to_home",toHome.text.toString().trim())
     .putString("travel_mode",transport.selectedItem?.toString() ?: "Пешком")
     .putString("morning_minutes",morningMinutes.text.toString().trim())
     .putString("bus_number",busNumber.text.toString().trim())
     .putString("walk_home_minutes",walkHome.text.toString().trim())
     .putString("bus_walk_minutes",busWalk.text.toString().trim())
     .putString("bus_wait_minutes",busWait.text.toString().trim())
     .putString("bus_ride_minutes",busRide.text.toString().trim())
     .putString("bus_final_walk_minutes",busFinalWalk.text.toString().trim())
     .putString("other_minutes",otherMinutes.text.toString().trim())
     .putBoolean("auto_after_last_lesson",auto.isChecked)
     .apply()
    Toast.makeText(this@MainActivity,"Настройки маршрута сохранены на устройстве",Toast.LENGTH_SHORT).show()
   }
  }
  content.addView(save,LinearLayout.LayoutParams(-1,dp(52)).apply{bottomMargin=dp(12)})
  val note=glassCard(18f).apply{setPadding(dp(14),dp(13),dp(14),dp(13))}
  note.addView(label("ЧТО БУДЕТ ДАЛЬШЕ",10f,0xFFC9BEFF.toInt(),true))
  note.addView(label("После последнего урока виджет автоматически переключится на дорогу домой. Время в пути укажи самостоятельно: пока приложение не рассчитывает пробки и движение транспорта в реальном времени.",12f,0xFFD0D5E4.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(7)})
  content.addView(note,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})
  val routeCard=glassCard(20f).apply{setPadding(dp(15),dp(13),dp(15),dp(13))}
  routeCard.addView(label("ПРОГРЕСС ДОРОГИ",10f,0xFFC9BEFF.toInt(),true))
  commuteProgressLabel=label("После последнего урока здесь появится расчёт пути",12f,Color.WHITE,true)
  routeCard.addView(commuteProgressLabel,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(7)})
  commuteProgressBar=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{
   max=100;progress=0
   if(Build.VERSION.SDK_INT>=21){progressTintList=android.content.res.ColorStateList.valueOf(uiAccent());progressBackgroundTintList=android.content.res.ColorStateList.valueOf(0x55FFFFFF)}
  }
  routeCard.addView(commuteProgressBar,LinearLayout.LayoutParams(-1,dp(6)).apply{topMargin=dp(9)})
  commuteProgressCard=routeCard
  content.addView(routeCard,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})
  updateCommuteProgress()
  scroll.addView(content)
  page.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
  return page
 }
 private fun buildSettingsPage():android.view.View {
  val page=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
  page.addView(pageHeader("ПЕРСОНАЛЬНЫЕ ПАРАМЕТРЫ","Настройки","Всё управление приложением в одном месте"),LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(14)})
  val scroll=ScrollView(this)
  val content=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
  fun setting(title:String,description:String,action:()->Unit) {
   val card=glassCard(21f).apply{
    orientation=LinearLayout.HORIZONTAL
    gravity=Gravity.CENTER_VERTICAL
    setPadding(dp(15),dp(14),dp(13),dp(14))
    isClickable=true
    isFocusable=true
    setOnClickListener{action()}
   }
   val texts=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
   texts.addView(label(title,15f,Color.WHITE,true))
   texts.addView(label(description,11f,0xFFB7C0D3.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(4)})
   card.addView(texts,LinearLayout.LayoutParams(0,-2,1f))
   card.addView(label("›",27f,0xFFC9BEFF.toInt(),true))
   content.addView(card,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(9)})
  }
  setting("School Premium",PremiumManager.cachedSummary(this)){startActivity(Intent(this,PremiumActivity::class.java))}
  setting("Электронный дневник","«Моя школа» · расписание, оценки и домашние задания"){PremiumGate.requirePremium(this@MainActivity,PremiumFeature.ELECTRONIC_DIARY){startActivity(Intent(this@MainActivity,DiaryActivity::class.java))}}
  setting("Расширенное расписание","Сохраняй профили занятий, режимы обучения и звонки; бесплатно доступны 2 профиля"){startActivity(Intent(this,ScheduleProfilesActivity::class.java))}
  setting("School Pets","Выбрать питомца, настроить анимации и звуки"){startActivity(Intent(this,SchoolPetsActivity::class.java))}
  setting("Учебный планер","Домашние задания, дедлайны и фокус-сессии"){startActivity(Intent(this,PlannerActivity::class.java))}
  setting("Режим обучения",if(collegeMode) "Колледж · расписание по неделям" else "Школа · обычное расписание"){showStudyModeDialog()}
  setting("Каникулы",HolidayStore.settingsDescription(this)){showHolidaySettingsDialog()}
  setting("Напоминания об уроках","1–2 минуты бесплатно · 5–10 минут и окончание урока — Premium"){showLessonReminderDialog()}
  content.addView(label("ВНЕШНИЙ ВИД",10f,0xFFC9BEFF.toInt(),true).apply{setPadding(dp(3),dp(2),0,dp(9))})
  setting("Оформление приложения","Цвета, прозрачность, фон и анимации"){showAppAppearance()}
   setting("Стекло во всём приложении","Полностью отключить или вернуть Liquid Glass в приложении и на всех виджетах"){showGlobalGlassDialog()}
  setting("Тест Liquid Glass","Проверить оригинальное WebGL-стекло на отдельном экране"){startActivity(Intent(this,LiquidGlassLabActivity::class.java))}
  setting("Настройка виджета","Цвет, стекло и размер текста"){showWidgetSettings()}
  setting("Проверить новогоднюю анимацию","Запустить салют и появление 2027 прямо сейчас · 15 секунд"){WidgetClock.startNewYearTest(this@MainActivity);Toast.makeText(this@MainActivity,"Новогодняя анимация запущена на виджетах",Toast.LENGTH_SHORT).show()}
  content.addView(label("ДАННЫЕ И ОБНОВЛЕНИЯ",10f,0xFFC9BEFF.toInt(),true).apply{setPadding(dp(3),dp(12),0,dp(9))})
  setting("Экспорт уроков и настроек","Сохранить расписание и оформление в JSON-файл"){exportBackup()}
  setting("Импорт уроков и настроек","Загрузить резервную копию из JSON-файла"){importBackup()}
  setting("Исходный код на GitHub","Открыть публичный репозиторий приложения"){openSourceCode()}
  setting("Мой Telegram-канал","Новости и обновления School Widget · @schoolwidget"){try { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://t.me/schoolwidget"))) } catch (_:Exception) { Toast.makeText(this,"Не удалось открыть Telegram",Toast.LENGTH_SHORT).show() }}
  setting("Проверить обновления","Установить последнюю версию School Widget"){UpdateChecker.check(this@MainActivity,true)}
  val versionName = try {
   val packageInfo = packageManager.getPackageInfo(packageName, 0)
   packageInfo.versionName ?: "неизвестно"
  } catch (_: Exception) { "неизвестно" }
  val versionCode = try {
   val packageInfo = packageManager.getPackageInfo(packageName, 0)
   if (Build.VERSION.SDK_INT >= 28) packageInfo.longVersionCode.toString() else packageInfo.versionCode.toString()
  } catch (_: Exception) { "—" }
  val versionCard = glassCard(18f).apply {
   orientation = LinearLayout.HORIZONTAL
   gravity = Gravity.CENTER_VERTICAL
   setPadding(dp(15), dp(12), dp(15), dp(12))
   addView(label("Версия приложения", 13f, Color.WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
   addView(label("v$versionName  ·  сборка $versionCode", 11f, 0xFFB7C0D3.toInt(), true))
  }
  content.addView(versionCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12); bottomMargin = dp(4) })
  content.addView(label("SCHOOL WIDGET  •  Сделано для удобного планирования",10f,0xFF8994AA.toInt()).apply{gravity=Gravity.CENTER;setPadding(0,dp(12),0,dp(12))})
  scroll.addView(content)
  page.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
  return page
 }
 private fun showGlobalGlassDialog() {
   val enabled=getSharedPreferences("school_app_appearance",MODE_PRIVATE).getBoolean("glass_everywhere_enabled",true)
   val next=!enabled
   AlertDialog.Builder(this)
    .setTitle(if(next) "Включить стекло везде?" else "Полностью отключить стекло?")
    .setMessage(if(next) "Liquid Glass вернётся в интерфейс приложения и на все виджеты." else "Liquid Glass будет отключено в карточках, кнопках, нижнем меню и на всех виджетах. Вместо него останутся обычные непрозрачные поверхности. Расписание и данные не изменятся.")
    .setNegativeButton("Отмена",null)
    .setPositiveButton(if(next) "Включить везде" else "Отключить везде"){_,_->
     getSharedPreferences("school_app_appearance",MODE_PRIVATE).edit().putBoolean("glass_everywhere_enabled",next).putBoolean("app_glass_enabled",next).apply()
     getSharedPreferences("school_widget_prefs",MODE_PRIVATE).edit().putBoolean("widget_glass",next).apply()
     val manager=AppWidgetManager.getInstance(this)
     manager.getAppWidgetIds(ComponentName(this,ScheduleWidget::class.java)).forEach { id ->
      getSharedPreferences("school_widget_instance_$id",MODE_PRIVATE).edit().putBoolean("widget_glass",next).apply()
     }
     loadAppAppearance()
     buildUi()
     render()
     ScheduleWidget.updateAll(this)
     Toast.makeText(this,if(next) "Стекло включено везде" else "Стекло отключено везде",Toast.LENGTH_LONG).show()
    }.show()
  }

private fun setButtonLabel(button:android.view.View,value:String) {
   when(button) {
    is LiquidGlassButton -> button.text=value
    is TextView -> button.text=value
   }
  }

 private fun showHolidaySettingsDialog() {
  val today=Calendar.getInstance()
  val defaultStart=HolidayStore.startDate(this).takeIf{it>0} ?: HolidayStore.dateKey(today)
  val defaultEnd=HolidayStore.endDate(this).takeIf{it>0} ?: run {
   (today.clone() as Calendar).apply{add(Calendar.DAY_OF_YEAR,14)}.let{HolidayStore.dateKey(it)}
  }
  var selectedStart=defaultStart
  var selectedEnd=defaultEnd

  val panel=LinearLayout(this).apply {
   orientation=LinearLayout.VERTICAL
   setPadding(dp(18),dp(7),dp(18),dp(4))
  }
  panel.addView(label("Выбери первый и последний день каникул. В эти даты виджет будет показывать «Каникулы», а уроки останутся сохранёнными.",12f,0xFFBEC7DA.toInt()),LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(13)})

  val startButton=glassButton("Начало: ${HolidayStore.formatDate(selectedStart)}").apply {
   setOnClickListener {
    val date=HolidayStore.calendarForDateKey(selectedStart)
    android.app.DatePickerDialog(this@MainActivity,{_,year,month,day->
     selectedStart=year*10000+(month+1)*100+day
     setButtonLabel(this,"Начало: ${HolidayStore.formatDate(selectedStart)}")
    },date.get(Calendar.YEAR),date.get(Calendar.MONTH),date.get(Calendar.DAY_OF_MONTH)).show()
   }
  }
  val endButton=glassButton("Окончание: ${HolidayStore.formatDate(selectedEnd)}").apply {
   setOnClickListener {
    val date=HolidayStore.calendarForDateKey(selectedEnd)
    android.app.DatePickerDialog(this@MainActivity,{_,year,month,day->
     selectedEnd=year*10000+(month+1)*100+day
     setButtonLabel(this,"Окончание: ${HolidayStore.formatDate(selectedEnd)}")
    },date.get(Calendar.YEAR),date.get(Calendar.MONTH),date.get(Calendar.DAY_OF_MONTH)).show()
   }
  }
  panel.addView(startButton,LinearLayout.LayoutParams(-1,dp(43)).apply{bottomMargin=dp(8)})
  panel.addView(endButton,LinearLayout.LayoutParams(-1,dp(43)).apply{bottomMargin=dp(10)})
  val enabledSwitch=Switch(this).apply {
   text="Включить каникулы"
   textSize=13f
   setTextColor(Color.WHITE)
   isChecked=HolidayStore.isEnabled(this@MainActivity)
  }
  panel.addView(enabledSwitch,LinearLayout.LayoutParams(-1,-2))

  val dialog=AlertDialog.Builder(this)
   .setTitle("Каникулы")
   .setView(panel)
   .setNegativeButton("Отмена",null)
   .setNeutralButton("Отключить",null)
   .setPositiveButton("Сохранить",null)
   .create()
  dialog.setOnShowListener {
   dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
    if(!enabledSwitch.isChecked) {
     HolidayStore.disable(this)
    } else {
     if(selectedEnd<selectedStart) {
      Toast.makeText(this,"Дата окончания не может быть раньше начала",Toast.LENGTH_LONG).show()
      return@setOnClickListener
     }
     HolidayStore.save(this,selectedStart,selectedEnd)
    }
    LessonStartReminderScheduler.refresh(this)
    LessonEndReminderScheduler.refresh(this)
    ScheduleWidget.updateAll(this)
    Toast.makeText(this,if(enabledSwitch.isChecked) "Каникулы сохранены" else "Каникулы отключены",Toast.LENGTH_SHORT).show()
    dialog.dismiss()
    showTab(currentTab)
   }
   dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
    HolidayStore.disable(this)
    LessonStartReminderScheduler.refresh(this)
    LessonEndReminderScheduler.refresh(this)
    ScheduleWidget.updateAll(this)
    Toast.makeText(this,"Режим каникул отключён",Toast.LENGTH_SHORT).show()
    dialog.dismiss()
    if(currentTab==0) showTab(0)
   }
  }
  dialog.show()
 }
 private fun buildDayNavigation():FrameLayout {
  // Keep the original seven separate day bubbles. There is deliberately no
  // shared capsule behind them, so Monday and Sunday stay inside the layout.
  val container=FrameLayout(this).apply {
   setBackgroundColor(Color.TRANSPARENT)
   clipChildren=true
   clipToPadding=true
  }

  dayNavBubble=LiquidNavBubbleView(this).apply {
   elevation=dp(2).toFloat()
   visibility=if(appGlassEnabled) android.view.View.VISIBLE else android.view.View.GONE
  }
  container.addView(
   dayNavBubble,
   FrameLayout.LayoutParams(dp(44),dp(44)).apply {
    topMargin=dp(9)
   }
  )

  dayNavRow=LinearLayout(this).apply {
   orientation=LinearLayout.HORIZONTAL
   gravity=Gravity.CENTER
   clipChildren=false
   clipToPadding=false
   // Keep the day labels above the moving glass lens.
   elevation=dp(4).toFloat()
  }

  dayNavButtons.clear()
  dayNavGlassButtons.clear()
  dayNavDateLabels.clear()
  dayNavNameLabels.clear()

  days.forEachIndexed { index,name ->
   val day=index+1
   val dateLabel=label(dayDateNumber(day).toString(),14f,0xFFE0E4EF.toInt(),true).apply {
    gravity=Gravity.CENTER
    includeFontPadding=false
   }
   val nameLabel=label(name.uppercase(Locale("ru")),9f,0xFF9EA8BD.toInt()).apply {
    gravity=Gravity.CENTER
    includeFontPadding=false
   }

   val slot=FrameLayout(this).apply {
    isClickable=true
    isFocusable=true
    setOnClickListener {
     if(selectedDay!=day) {
      val previous=selectedDay
      selectedDay=day
      render(previous)
     }
    }
   }

   // Each unselected day keeps its own small frosted-glass circle.
   val glassSurface=android.view.View(this).apply {
    visibility=if(appGlassEnabled) android.view.View.VISIBLE else android.view.View.GONE
    background=LiquidGlassDrawable(
     if(winterTheme) 0x3856B8D0 else 0x35FFFFFF,
     dp(23).toFloat(),
     62,
     uiAccent(),
     winterTheme
    )
    alpha=0.62f
    importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
   }
   slot.addView(
    glassSurface,
    FrameLayout.LayoutParams(dp(44),dp(44),Gravity.CENTER)
   )

   val stack=LinearLayout(this).apply {
    orientation=LinearLayout.VERTICAL
    gravity=Gravity.CENTER
    addView(dateLabel,LinearLayout.LayoutParams(-1,-2))
    addView(nameLabel,LinearLayout.LayoutParams(-1,-2).apply {
     topMargin=dp(2)
    })
   }
   slot.addView(stack,FrameLayout.LayoutParams(-1,-1))

   dayNavButtons.add(slot)
   dayNavGlassButtons.add(glassSurface)
   dayNavDateLabels.add(dateLabel)
   dayNavNameLabels.add(nameLabel)
   dayNavRow.addView(slot,LinearLayout.LayoutParams(0,-1,1f))
  }

  // The selected lens is a single view that moves between the seven circles.
  // Its X position is clamped to the day bar, preventing edge overflow.
  container.addView(dayNavRow,FrameLayout.LayoutParams(-1,-1))
  container.post { updateDayNavigation(selectedDay,selectedDay,false) }
  return container
 }

 private fun blendDayTextColor(from:Int,to:Int,amount:Float):Int {
  val t=amount.coerceIn(0f,1f)
  fun mix(a:Int,b:Int)= (a+(b-a)*t).toInt()
  return Color.argb(
   mix(Color.alpha(from),Color.alpha(to)),
   mix(Color.red(from),Color.red(to)),
   mix(Color.green(from),Color.green(to)),
   mix(Color.blue(from),Color.blue(to))
  )
 }

 /**
  * Blend each day with the glass lens according to its real overlap.
  * Text gradually darkens only while the moving lens covers that circle;
  * the circle's own frosted disc fades at the same time.
  */
 private fun applyDayNavigationCoverage(bubbleLeft:Float,bubbleScaleX:Float) {
  val bubble=dayNavBubble ?: return
  if(dayNavRow.childCount!=days.size || bubble.width<=0) return

  val halfStretch=bubble.width*(bubbleScaleX-1f)*0.5f
  val lensLeft=bubbleLeft-halfStretch
  val lensRight=bubbleLeft+bubble.width+halfStretch
  val lensWidth=(lensRight-lensLeft).coerceAtLeast(1f)
  val rowOffset=dayNavRow.left.toFloat()

  dayNavButtons.forEachIndexed { index,item ->
   val circleLeft=rowOffset+item.left
   val circleRight=rowOffset+item.right
   val overlap=(minOf(lensRight,circleRight)-maxOf(lensLeft,circleLeft))
    .coerceAtLeast(0f)
   val maxOverlap=minOf(lensWidth,item.width.toFloat()).coerceAtLeast(1f)
   val linear=(overlap/maxOverlap).coerceIn(0f,1f)
   // Smoothstep avoids a visible threshold as the edge passes over a label.
   val coverage=linear*linear*(3f-2f*linear)

   dayNavDateLabels.getOrNull(index)?.setTextColor(
    blendDayTextColor(0xFFE0E4EF.toInt(),0xFF234657.toInt(),coverage)
   )
   dayNavNameLabels.getOrNull(index)?.setTextColor(
    blendDayTextColor(0xFF9EA8BD.toInt(),0xFF31586A.toInt(),coverage)
   )
   // Reveal the moving lens underneath without a sudden switch in visibility.
   dayNavGlassButtons.getOrNull(index)?.alpha=0.62f*(1f-coverage)
  }
 }

 private fun updateDayNavigation(previousDay:Int,selected:Int,animate:Boolean) {
  val shouldAnimate=appAnimations && animate && previousDay!=selected

  dayBar.post {
   if(selected!=selectedDay) return@post
   val bubble=dayNavBubble ?: return@post
   if(dayNavRow.childCount!=days.size || dayBar.width<=0) return@post

   val item=dayNavRow.getChildAt(selected.coerceIn(1,days.size)-1)
   val bubbleSize=minOf(
    dp(44),
    (item.width-dp(4)).coerceAtLeast(dp(28)),
    (dayBar.width-dp(2)).coerceAtLeast(dp(28))
   )
   val params=bubble.layoutParams as FrameLayout.LayoutParams
   if(params.width!=bubbleSize || params.height!=bubbleSize ||
      params.topMargin!=(dayBar.height-bubbleSize)/2) {
    params.width=bubbleSize
    params.height=bubbleSize
    params.leftMargin=0
    params.topMargin=(dayBar.height-bubbleSize)/2
    params.gravity=Gravity.TOP or Gravity.LEFT
    bubble.layoutParams=params
   }

   val targetX=(item.left+(item.width-bubbleSize)/2f)
    .coerceIn(0f,(dayBar.width-bubbleSize).coerceAtLeast(0).toFloat())
   val animateThisMove=shouldAnimate && kotlin.math.abs(targetX-bubble.translationX)>1f

   bubble.moveTo(
    targetX,
    animateThisMove,
    onPositionChanged={left,scale->applyDayNavigationCoverage(left,scale)}
   )
  }
 }

 private fun render(previousDay:Int?=null) {
  updateDayNavigation(previousDay ?: selectedDay, selectedDay, previousDay != null)
  list.removeAllViews()
  val rawLessons=data[selectedDay]?:mutableListOf()
  val lessons=rawLessons.mapIndexed{index,lesson->index to lesson}.filter{weekMatches(it.second)}
  val activeCount=lessons.count{it.second.status!="cancelled"}
  val cancelledCount=lessons.count{it.second.status=="cancelled"}
  info.text=when {
   lessons.isNotEmpty() && cancelledCount>0 -> "ЗАНЯТИЯ · $activeCount АКТИВНЫХ · $cancelledCount ОТМЕНЁН"
   lessons.isNotEmpty() -> "ЗАНЯТИЯ · $activeCount"
   rawLessons.isNotEmpty()->"НЕТ ЗАНЯТИЙ ДЛЯ ВЫБРАННОЙ НЕДЕЛИ"
   else->"ПОКА НЕТ ЗАНЯТИЙ НА ЭТОТ ДЕНЬ"
  }
  animateEntrance(info,0,220)
  if(lessons.isEmpty()){
   val empty=LinearLayout(this).apply{
    orientation=LinearLayout.VERTICAL
    gravity=Gravity.CENTER
    setPadding(dp(18),dp(28),dp(18),dp(28))
    background=glassBackground(0x22FFFFFF,20f)
    if(winterTheme) foreground=WinterSnowCapDrawable(resources.displayMetrics.density,20f)
   }
   empty.addView(label("✦",28f,0xFFB8A9FF.toInt(),true).apply{gravity=Gravity.CENTER})
   empty.addView(label(if(rawLessons.isNotEmpty()) "На этой неделе свободно" else "Свободный день",17f,Color.WHITE,true).apply{gravity=Gravity.CENTER})
   empty.addView(label(if(rawLessons.isNotEmpty()) "Переключи числитель / знаменатель или добавь занятия" else "Можно немного передохнуть",13f,0xFFB5B9C9.toInt()).apply{gravity=Gravity.CENTER})
   list.addView(empty,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(4)})
   animateEntrance(empty,0,300)
  }
  lessons.forEachIndexed{idx,pair->
   val originalIndex=pair.first
   val l=pair.second
   val row=LinearLayout(this).apply{
    orientation=LinearLayout.HORIZONTAL
    gravity=Gravity.CENTER_VERTICAL
    setPadding(dp(9),dp(if(appCompact)6 else 8),dp(6),dp(if(appCompact)6 else 8))
    background=glassBackground(0x35FFFFFF,19f)
    if(winterTheme) foreground=WinterSnowCapDrawable(resources.displayMetrics.density,19f)
   }
   val accent=android.view.View(this).apply{background=glassBackground(if(idx==0)appAccent else 0xFF65708D.toInt(),4f)}
   row.addView(accent,LinearLayout.LayoutParams(dp(3),dp(30)).apply{marginEnd=dp(8)})
   val lessonText=buildString {
    append(l.subject)
    if(l.start.isNotBlank() && l.end.isNotBlank()) append("  ·  ${l.start}–${l.end}")
    else append("  ·  время не указано")
    if(l.status!="cancelled" && l.cabinet.isNotBlank()) append(if(l.status=="room_changed") "  ·  ↗ новый каб. ${l.cabinet}" else "  ·  каб. ${l.cabinet}")
    if(l.weekType!="all") append(if(l.weekType=="numerator") "  ·  числитель" else "  ·  знаменатель")
    if(l.statusNote.isNotBlank()) append("  ·  ${l.statusNote}")
   }
   row.addView(label(lessonText,13f,Color.WHITE,idx==0).apply {
    maxLines=1
    ellipsize=android.text.TextUtils.TruncateAt.END
   },LinearLayout.LayoutParams(0,-2,1f))
   if(l.status=="cancelled") {
    val cancelledBadge=label("ОТМЕНЁН",9f,0xFFFFB4BE.toInt(),true).apply {
     setPadding(dp(7),dp(4),dp(7),dp(4))
     background=android.graphics.drawable.GradientDrawable().apply {
      setColor(0x33FF6478);cornerRadius=dp(8).toFloat();setStroke(dp(1),0x99FF8998.toInt())
     }
    }
    row.addView(cancelledBadge,LinearLayout.LayoutParams(-2,-2).apply{marginStart=dp(5);marginEnd=dp(3)})
   }
   row.tag=originalIndex
   row.isClickable=true;row.isFocusable=true;row.setOnClickListener{editLesson(originalIndex)}
   row.setOnLongClickListener { view ->
    val clip=android.content.ClipData.newPlainText("lesson_index",originalIndex.toString())
    val shadow=android.view.View.DragShadowBuilder(view)
    if(android.os.Build.VERSION.SDK_INT>=24) view.startDragAndDrop(clip,shadow,view,0) else @Suppress("DEPRECATION") view.startDrag(clip,shadow,view,0)
    view.animate().scaleX(1.035f).scaleY(1.035f).alpha(0.82f).setDuration(140).start()
    true
   }
   row.setOnDragListener { target,event ->
    when(event.action) {
     android.view.DragEvent.ACTION_DRAG_STARTED -> true
     android.view.DragEvent.ACTION_DRAG_ENTERED -> { target.animate().scaleX(1.018f).scaleY(1.018f).setDuration(110).start(); true }
     android.view.DragEvent.ACTION_DRAG_EXITED -> { target.animate().scaleX(1f).scaleY(1f).setDuration(110).start(); true }
     android.view.DragEvent.ACTION_DROP -> {
      val from=event.clipData.getItemAt(0).text.toString().toIntOrNull()
      val to=target.tag as? Int
      val items=data[selectedDay]
      if(from!=null&&to!=null&&items!=null&&from in items.indices&&to in items.indices&&from!=to) {
       val moved=items.removeAt(from);items.add(to,moved);persist();render()
       Toast.makeText(this,"Порядок уроков изменён",Toast.LENGTH_SHORT).show()
      }
      true
     }
     android.view.DragEvent.ACTION_DRAG_ENDED -> { target.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(160).start(); true }
     else -> true
    }
   }
   row.setOnTouchListener { view,event ->
    if(event.action==android.view.MotionEvent.ACTION_DOWN) view.animate().scaleX(0.988f).scaleY(0.988f).setDuration(85).start()
    if(event.action==android.view.MotionEvent.ACTION_UP||event.action==android.view.MotionEvent.ACTION_CANCEL) view.animate().scaleX(1f).scaleY(1f).translationY(0f).setDuration(220).setInterpolator(android.view.animation.OvershootInterpolator(1.12f)).start()
    false
   }
   val del=label("✕",16f,0xFFFFA0AA.toInt(),true).apply{
    gravity=Gravity.CENTER
    setPadding(dp(9),dp(7),dp(9),dp(7))
    background=android.graphics.drawable.GradientDrawable().apply {
     shape=android.graphics.drawable.GradientDrawable.OVAL
     setColor(0x332D101B);setStroke(dp(1),0x99FF8998.toInt())
    }
    contentDescription="Удалить занятие"
    setOnClickListener{
     AlertDialog.Builder(this@MainActivity).setTitle("Удалить занятие?")
      .setMessage("«${l.subject}» будет удалён из расписания.")
      .setNegativeButton("Отмена",null)
      .setPositiveButton("Удалить"){_,_->data[selectedDay]?.removeAt(originalIndex);persist();render()}
      .show()
    }
   }
   row.addView(del,LinearLayout.LayoutParams(dp(36),dp(36)).apply{marginStart=dp(5)})
   list.addView(row,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(7)})
   animateEntrance(row,idx,280)
  }


 }

 @Deprecated("Deprecated in Android")
 override fun onActivityResult(requestCode:Int,resultCode:Int,dataIntent:Intent?) {
  super.onActivityResult(requestCode,resultCode,dataIntent)
  if(requestCode==9401 && resultCode==RESULT_OK) {
   val uri=dataIntent?.data ?: return
   try {
    // Copy the selected image into app-private storage. Gallery providers may
    // grant only temporary access, so keeping their URI breaks widget refreshes.
    WidgetDebugLog.log(this,"Выбрано фото: scheme=${uri.scheme}, mime=${contentResolver.getType(uri) ?: "unknown"}")
    val targetWidgetId=editingWidgetId
    val imageName=targetWidgetId?.let{"widget_background_image_$it"} ?: "widget_background_image"
    val imageFile=getFileStreamPath(imageName)
    contentResolver.openInputStream(uri)?.use { input ->
     openFileOutput(imageName,MODE_PRIVATE).use { output -> input.copyTo(output) }
    } ?: throw IllegalStateException("Галерея не передала изображение")
    if(!imageFile.exists() || imageFile.length()==0L) throw IllegalStateException("Файл фото пустой")
    val savedUri=android.net.Uri.fromFile(imageFile).toString()
    WidgetVideoBackground.clear(this,targetWidgetId)
     (if(targetWidgetId!=null) getSharedPreferences("school_widget_instance_$targetWidgetId",MODE_PRIVATE) else getSharedPreferences("school_widget_prefs",MODE_PRIVATE)).edit()
      .putString("widget_background_uri",savedUri)
      .putBoolean("widget_video_enabled",false)
      .remove("widget_video_frame_count")
      .remove("widget_video_duration_ms")
      .putBoolean("instance_configured",targetWidgetId!=null).commit()
    widgetVideoStatus?.text="Видео не выбрано"
    widgetVideoClearButton?.visibility=android.view.View.GONE
    widgetPhotoClearButton?.visibility=android.view.View.VISIBLE
    WidgetDebugLog.log(this,"Фото скопировано: exists=${imageFile.exists()}, bytes=${imageFile.length()}, uriScheme=file")
    ScheduleWidget.updateAll(this)
    WidgetDebugLog.log(this,"Запрошено обновление всех виджетов после выбора фото")
    Toast.makeText(this,"Фото сохранено. Если фон не изменился, отправь диагностические логи.",Toast.LENGTH_LONG).show()
   } catch(e:Exception) {
    WidgetDebugLog.log(this,"ОШИБКА выбора/сохранения фото: ${e.javaClass.simpleName}: ${e.localizedMessage}")
    Toast.makeText(this,"Не удалось сохранить фото: ${e.localizedMessage ?: "ошибка доступа"}",Toast.LENGTH_LONG).show()
   }
  } else if(requestCode==9402 && resultCode==RESULT_OK) {
   val uri=dataIntent?.data ?: return
   beginWidgetVideoImport(uri,editingWidgetId)
  } else if(requestCode==9403 && resultCode==RESULT_OK) {
   val uri=dataIntent?.data ?: return
   try {
    saveAppBackgroundPhoto(uri)
    Toast.makeText(this,"Фото установлено на фон приложения",Toast.LENGTH_LONG).show()
   } catch(e:Exception) {
    Toast.makeText(this,"Не удалось установить фото: ${e.localizedMessage ?: "ошибка доступа"}",Toast.LENGTH_LONG).show()
   }
  } else if(requestCode==IMPORT_REQUEST && resultCode==RESULT_OK) {
   val uri=dataIntent?.data ?: return
   importBackupFrom(uri)
  } else if((requestCode==OCR_SCHEDULE_REQUEST || requestCode==OCR_BELLS_REQUEST) && resultCode==RESULT_OK) {
   val uri=dataIntent?.data ?: return
   // Persist the document grant before OCR starts on a background thread.
   try {
    contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
   } catch(_:SecurityException) {
    // Some providers offer temporary access only.
   } catch(_:IllegalArgumentException) {
    // Provider does not support persistable grants.
   }
   recognizeSchedulePhoto(uri,requestCode)
  } else if(requestCode==BACKUP_REQUEST && resultCode==RESULT_OK) {
   val uri=dataIntent?.data ?: return
   try {
    contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(createBackupJson()) }
     ?: throw IllegalStateException("Не удалось открыть файл")
    Toast.makeText(this,"Резервная копия сохранена",Toast.LENGTH_LONG).show()
   } catch(e:Exception) {
    Toast.makeText(this,"Ошибка экспорта: ${e.localizedMessage ?: "неизвестная ошибка"}",Toast.LENGTH_LONG).show()
   }
  }
 }
 private fun editLesson(index:Int) {
  val lesson=data[selectedDay]?.getOrNull(index) ?: return
  val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(8),dp(18),dp(8))}
  val subject=EditText(this).apply{hint="Название занятия";setSingleLine();setText(lesson.subject)}
  val useBells=GlassControls.switch(this, uiAccent()).apply {
   text="Автоматически по звонкам школы";setTextColor(Color.WHITE);textSize=13f
   isChecked=schoolBellPrefs().getBoolean("configured",false) && lesson.start.isNotBlank()
  }
  val start=EditText(this).apply{hint="Начало ЧЧ:ММ";setSingleLine();setText(lesson.start)}
  val end=EditText(this).apply{hint="Конец ЧЧ:ММ";setSingleLine();setText(lesson.end)}
  fun syncTimeFields(){start.visibility=if(useBells.isChecked) android.view.View.GONE else android.view.View.VISIBLE;end.visibility=start.visibility}
  useBells.setOnCheckedChangeListener{_,_->syncTimeFields()};syncTimeFields()
  val cabinet=EditText(this).apply{hint="Кабинет (необязательно)";setSingleLine();setText(lesson.cabinet)}
  val status=Spinner(this).apply{adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,listOf("Обычный урок","Отменён","Кабинет изменён"));setSelection(listOf("normal","cancelled","room_changed").indexOf(lesson.status).coerceAtLeast(0))}
  val note=EditText(this).apply{hint="Комментарий / причина (необязательно)";setSingleLine();setText(lesson.statusNote)}
  panel.addView(subject);panel.addView(useBells);panel.addView(start);panel.addView(end);panel.addView(cabinet)
  panel.addView(label("СТАТУС УРОКА",10f,0xFFC9BEFF.toInt(),true));panel.addView(status,LinearLayout.LayoutParams(-1,dp(46)));panel.addView(note)
  val dialog=AlertDialog.Builder(this).setTitle("Изменить занятие").setView(ScrollView(this).apply{addView(panel)})
   .setNegativeButton("Отмена",null).setNeutralButton("Удалить",null).setPositiveButton("Сохранить",null).create()
  dialog.setOnShowListener{
   keepDialogButtonsInline(dialog,true)
   dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener{data[selectedDay]?.removeAt(index);persist();render();dialog.dismiss()}
   dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
    val n=subject.text.toString().trim();val room=cabinet.text.toString().trim()
    val times=if(useBells.isChecked) schoolBellTime(index) else start.text.toString().trim() to end.text.toString().trim()
    val noTime=times.first.isBlank()&&times.second.isBlank()
    val hasTime=valid(times.first)&&valid(times.second)&&times.first<times.second
    if(n.isBlank()){subject.error="Введи название урока";return@setOnClickListener}
    if(!noTime&&!hasTime){Toast.makeText(this,"Укажи корректное время или включи звонки школы",Toast.LENGTH_LONG).show();return@setOnClickListener}
    data[selectedDay]?.set(index,Lesson(n,times.first,times.second,room,"all",listOf("normal","cancelled","room_changed")[status.selectedItemPosition],note.text.toString().trim()))
    persist();render();dialog.dismiss()
   }
  }
  dialog.show()
 }

 private fun showWeeklySummary() {
  val names=listOf("Пн","Вт","Ср","Чт","Пт","Сб","Вс")
  val visibleLessons=(1..7).associateWith{day->lessonsForDay(day,false)}
  val counts=(1..7).map{visibleLessons[it].orEmpty().size}
  val cancelledCounts=(1..7).map{day->data[day].orEmpty().count{weekMatches(it)&&it.status=="cancelled"}}
  val total=counts.sum()
  val totalMinutes=(1..7).sumOf{day->
   visibleLessons[day].orEmpty().sumOf{lesson->
    if(lesson.start.isBlank() || lesson.end.isBlank()) 0 else {
     val start=lesson.start.split(":").let{it[0].toInt()*60+it[1].toInt()}
     val end=lesson.end.split(":").let{it[0].toInt()*60+it[1].toInt()}
     (end-start).coerceAtLeast(0)
    }
   }
  }
  val hours=totalMinutes/60
  val minutes=totalMinutes%60
  val busiest=counts.maxOrNull() ?: 0
  val busiestNames=if(busiest==0) "—" else names.filterIndexed{index,_->counts[index]==busiest}.joinToString(", ")
  val freeDays=names.filterIndexed{index,_->counts[index]==0}
  val panel=LinearLayout(this).apply{
   orientation=LinearLayout.VERTICAL
   setPadding(dp(20),dp(10),dp(20),dp(4))
  }
  val summary=glassCard(20f).apply{
   setPadding(dp(16),dp(14),dp(16),dp(14))
   addView(label("📚  $total занятий за неделю",17f,Color.WHITE,true))
   addView(label("⏱  $hours ч $minutes мин учебного времени",13f,0xFFD0D5E4.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(7)})
   addView(label("🔥  Самые загруженные дни: $busiestNames",12f,0xFFC9BEFF.toInt(),true),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(7)})
   val cancelledTotal=cancelledCounts.sum()
   if(cancelledTotal>0) addView(label("❌  Отменённых уроков: $cancelledTotal",11f,0xFFFF9EAA.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(6)})
  }
  panel.addView(summary,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(14)})
  panel.addView(label("РАСПРЕДЕЛЕНИЕ ПО ДНЯМ",10f,0xFFC9BEFF.toInt(),true).apply{setPadding(dp(2),0,0,dp(8))})
  val maxCount=counts.maxOrNull()?.coerceAtLeast(1) ?: 1
  names.forEachIndexed{index,name->
   val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
   row.addView(label(name,12f,Color.WHITE,true),LinearLayout.LayoutParams(dp(28),-2))
   val track=FrameLayout(this).apply{background=glassBackground(0x24FFFFFF,8f);clipToOutline=true}
   val fill=android.view.View(this).apply{background=glassBackground(appAccent,8f)}
   track.addView(fill,FrameLayout.LayoutParams(0,dp(9),Gravity.START or Gravity.CENTER_VERTICAL))
   track.post {
    val targetWidth=(track.width*counts[index].toFloat()/maxCount).toInt()
    if(appAnimations) {
     val grow=android.animation.ValueAnimator.ofInt(0,targetWidth).apply {
      duration=560L
      startDelay=index*48L
      interpolator=android.view.animation.DecelerateInterpolator(1.5f)
      addUpdateListener { animator ->
       fill.layoutParams=FrameLayout.LayoutParams(animator.animatedValue as Int,dp(9),Gravity.START or Gravity.CENTER_VERTICAL)
      }
     }
     grow.start()
    } else {
     fill.layoutParams=FrameLayout.LayoutParams(targetWidth,dp(9),Gravity.START or Gravity.CENTER_VERTICAL)
    }
   }
   row.addView(track,LinearLayout.LayoutParams(0,dp(18),1f).apply{marginStart=dp(8);marginEnd=dp(8)})
   val countLabel=if(cancelledCounts[index]>0) "${counts[index]} · -${cancelledCounts[index]}" else counts[index].toString()
   row.addView(label(countLabel,11f,if(cancelledCounts[index]>0) 0xFFFF9EAA.toInt() else 0xFFD0D5E4.toInt(),true),LinearLayout.LayoutParams(dp(34),-2))
   panel.addView(row,LinearLayout.LayoutParams(-1,dp(30)))
  }
  val freeText=if(freeDays.isEmpty()) "Свободных дней нет" else "Свободные дни: "+freeDays.joinToString(", ")
  panel.addView(label(freeText,12f,0xFFB7C0D3.toInt()).apply{setPadding(dp(2),dp(9),0,0)})
  AlertDialog.Builder(this).setTitle("Итоги недели").setView(panel)
   .setPositiveButton("Отлично",null).show()
 }

 private fun copyDayDialog() {
  val names=arrayOf("Пн","Вт","Ср","Чт","Пт","Сб","Вс")
  AlertDialog.Builder(this).setTitle("Скопировать расписание в день").setItems(names){_,which->
   val target=which+1
   if(target==selectedDay){Toast.makeText(this,"Это уже выбранный день",Toast.LENGTH_SHORT).show();return@setItems}
   AlertDialog.Builder(this).setTitle("Заменить расписание?")
    .setMessage("Расписание дня ${names[target-1]} будет заменено копией дня ${names[selectedDay-1]}.")
    .setNegativeButton("Отмена",null).setPositiveButton("Скопировать"){_,_->
     data[target]=data[selectedDay].orEmpty().map{it.copy()}.toMutableList();persist()
     Toast.makeText(this,"Расписание скопировано",Toast.LENGTH_SHORT).show()
    }.show()
  }.setNegativeButton("Отмена",null).show()
 }

 private fun addCollegePair() {
  val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(8),dp(18),0)}
  fun field(hint:String,value:String=""):EditText {
   val e=EditText(this).apply{this.hint=hint;setSingleLine();setText(value);setTextColor(Color.WHITE);setHintTextColor(0xFF8993AA.toInt())}
   panel.addView(e,LinearLayout.LayoutParams(-1,dp(48)).apply{bottomMargin=dp(5)})
   return e
  }
  panel.addView(label("ОДНА ПАРА = ОДИН ДЛИТЕЛЬНЫЙ УРОК",11f,0xFFC9BEFF.toInt(),true))
  panel.addView(label("Укажи предмет и общее время всей пары, включая её продолжительность.",12f,0xFFB8C0D4.toInt()).apply{setPadding(0,dp(5),0,dp(8))})
  val subject=field("Название предмета")
  val start=field("Начало пары, например 08:30")
  val end=field("Окончание пары, например 10:00")
  val cabinet=field("Кабинет (необязательно)")
  AlertDialog.Builder(this).setTitle("Добавить пару").setView(panel)
   .setNegativeButton("Отмена",null).setPositiveButton("Сохранить"){_,_->
    val name=subject.text.toString().trim()
    val from=start.text.toString().trim()
    val to=end.text.toString().trim()
    val room=cabinet.text.toString().trim()
    if(name.isNotEmpty()&&valid(from)&&valid(to)&&from<to) {
     data.getOrPut(selectedDay){mutableListOf()}.add(Lesson(name,from,to,room))
     data[selectedDay]=data[selectedDay]!!.sortedWith(compareBy<Lesson>{it.start.isBlank()}.thenBy{it.start}).toMutableList()
     persist();render()
    } else Toast.makeText(this,"Укажи предмет и корректное время начала и окончания пары.",Toast.LENGTH_LONG).show()
   }.show()
 }
 private fun addLesson() {
  val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(8),dp(18),dp(8))}
  val subject=EditText(this).apply{hint="Название урока";setSingleLine()}
  val useBells=GlassControls.switch(this, uiAccent()).apply{text="Автоматически по звонкам школы";setTextColor(Color.WHITE);isChecked=schoolBellPrefs().getBoolean("configured",false)}
  val start=EditText(this).apply{hint="Начало, например 08:30";setSingleLine()}
  val end=EditText(this).apply{hint="Конец, например 09:15";setSingleLine()}
  fun syncTimeFields(){start.visibility=if(useBells.isChecked) android.view.View.GONE else android.view.View.VISIBLE;end.visibility=start.visibility}
  useBells.setOnCheckedChangeListener{_,_->syncTimeFields()};syncTimeFields()
  val cabinet=EditText(this).apply{hint="Кабинет (необязательно)";setSingleLine()}
  val status=Spinner(this).apply{adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,listOf("Обычный урок","Отменён","Кабинет изменён"))}
  val note=EditText(this).apply{hint="Комментарий / причина (необязательно)";setSingleLine()}
  panel.addView(subject);panel.addView(useBells);panel.addView(start);panel.addView(end);panel.addView(cabinet)
  panel.addView(label("СТАТУС УРОКА",10f,0xFFC9BEFF.toInt(),true));panel.addView(status,LinearLayout.LayoutParams(-1,dp(46)));panel.addView(note)
  val dialog=AlertDialog.Builder(this).setTitle("Новый урок").setView(ScrollView(this).apply{addView(panel)})
   .setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create()
  dialog.setOnShowListener{
   keepDialogButtonsInline(dialog)
   dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
    val n=subject.text.toString().trim();val room=cabinet.text.toString().trim()
    val position=data[selectedDay].orEmpty().size
    val times=if(useBells.isChecked) schoolBellTime(position) else start.text.toString().trim() to end.text.toString().trim()
    val noTime=times.first.isBlank()&&times.second.isBlank();val hasTime=valid(times.first)&&valid(times.second)&&times.first<times.second
    if(n.isBlank()){subject.error="Введи название урока";return@setOnClickListener}
    if(!noTime&&!hasTime){Toast.makeText(this,"Укажи оба времени или включи звонки школы",Toast.LENGTH_LONG).show();return@setOnClickListener}
    val created=Lesson(n,times.first,times.second,room,"all",listOf("normal","cancelled","room_changed")[status.selectedItemPosition],note.text.toString().trim())
    data.getOrPut(selectedDay){mutableListOf()}.add(created)
    persist();render();dialog.dismiss()
   }
  }
  dialog.show()
 }

 private fun showWidgetSettings(widgetId:Int?=null) {
  val manager=AppWidgetManager.getInstance(this)
  val installedIds=manager.getAppWidgetIds(ComponentName(this,ScheduleWidget::class.java))
  if(widgetId==null && installedIds.size>1) {
   val choices=arrayOf("Общие настройки по умолчанию")+installedIds.map{"Отдельный виджет #$it"}
   AlertDialog.Builder(this).setTitle("Что настраиваем?").setItems(choices){_,which->
    if(which==0) showWidgetSettings(-1) else showWidgetSettings(installedIds[which-1])
   }.setNegativeButton("Отмена",null).show()
   return
  }
  val targetId=when {
   widgetId==-1 -> null
   widgetId!=null -> widgetId
   installedIds.size==1 -> installedIds[0]
   else -> null
  }
  editingWidgetId=targetId
  val globalPrefs=getSharedPreferences("school_widget_prefs",MODE_PRIVATE)
  val prefs=if(targetId==null) globalPrefs else getSharedPreferences("school_widget_instance_$targetId",MODE_PRIVATE).also{instance->
   if(!instance.getBoolean("instance_configured",false)) {
    val editor=instance.edit()
    globalPrefs.all.forEach{(key,value)->when(value){
     is String->editor.putString(key,value)
     is Boolean->editor.putBoolean(key,value)
     is Int->editor.putInt(key,value)
     is Long->editor.putLong(key,value)
     is Float->editor.putFloat(key,value)
     is Set<*>->editor.putStringSet(key,value.filterIsInstance<String>().toSet())
    }}
    editor.putBoolean("instance_configured",true).apply()
    if(globalPrefs.getBoolean("widget_video_enabled",false)) {
     WidgetVideoBackground.copy(this,null,targetId)
    }
   }
  }
  val names=arrayOf("Золотой","Синий","Фиолетовый","Изумрудный","Графитовый")
  val keys=arrayOf("amber","blue","purple","emerald","graphite")
  val colors=intArrayOf(0xFFD49A35.toInt(),0xFF3986D8.toInt(),0xFF8055D9.toInt(),0xFF269B78.toInt(),0xFF555565.toInt())
  var widgetMaterialYou=prefs.getBoolean("widget_material_you",false)
  var selectedTheme=if(widgetMaterialYou) "custom" else (prefs.getString("widget_theme","amber") ?: "amber")
  var selectedColor=if(widgetMaterialYou) systemMaterialAccent() else prefs.getInt("widget_custom_color_value",Color.rgb(124,77,255))
  var customChosen=selectedTheme=="custom" || widgetMaterialYou
  if(!customChosen) selectedColor=colors[keys.indexOf(selectedTheme).coerceAtLeast(0)]
  var glassEnabled=prefs.getBoolean("widget_glass",true)
  var selectedTextSize=prefs.getInt("widget_text_size",1).coerceIn(0,2)
  var selectedWidgetStyle=prefs.getString("widget_style","classic") ?: "classic"
  if(selectedWidgetStyle=="focus" && !PremiumManager.isActive(this)) selectedWidgetStyle="classic"
  var opacityPreview=prefs.getInt("widget_opacity",85).coerceIn(0,100)
  var radiusPreview=prefs.getInt("widget_corner_radius",22).coerceIn(0,40)
  fun rounded(view:android.view.View,color:Int,radius:Float=18f) {
   val d=android.graphics.drawable.GradientDrawable();d.setColor(color);d.cornerRadius=dp(radius.toInt()).toFloat();view.background=d
  }
  fun section(text:String)=label(text,11f,0xFF9292A8.toInt(),true).apply{setPadding(0,dp(14),0,dp(7))}
  val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(8),dp(18),dp(18))}
  val preview=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(14),dp(16),dp(14))}
  val previewTop=label("●  SCHOOL WIDGET",10f,Color.WHITE,true)
  val previewSubject=label("Математика",17f,Color.WHITE,true)
  val previewTime=label("08:30 — 09:15",23f,Color.WHITE,true)
  val previewBottom=label("Начнётся через 12 минут",12f,Color.WHITE)
  preview.addView(previewTop);preview.addView(previewSubject,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12)});preview.addView(previewTime,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(4)});preview.addView(previewBottom,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(6)})
  rounded(preview,selectedColor,22f)
  panel.addView(section("ПРЕДПРОСМОТР"));panel.addView(preview,LinearLayout.LayoutParams(-1,-2))
  panel.addView(section("ВИД ВИДЖЕТА"))
  val widgetStyleGroup=RadioGroup(this).apply{orientation=RadioGroup.VERTICAL}
  arrayOf("Классический — подробный","Компактный — для маленького места","Следующий урок — с блоком дальше","❄ Зимний — морозное стекло и снег").forEachIndexed{index,title->
   widgetStyleGroup.addView(GlassControls.radioButton(this, uiAccent()).apply{
    text=title;textSize=13f;setTextColor(Color.WHITE);id=8000+index
    buttonTintList=android.content.res.ColorStateList.valueOf(0xFF52C7A5.toInt())
    isChecked=(index==when(selectedWidgetStyle){"compact"->1;"focus"->2;"winter"->3;else->0})
   })
  }
  panel.addView(widgetStyleGroup)
  panel.addView(label(if(targetId==null) "Общие настройки по умолчанию для новых и ещё не настроенных виджетов." else "Эти параметры относятся только к выбранному виджету. Остальные виджеты не изменятся.",11f,0xFFB8B8C8.toInt()))
  val previewHex=label("",11f,0xFFB8B8C8.toInt()).apply{gravity=Gravity.CENTER;setPadding(0,dp(6),0,0)}
  panel.addView(previewHex)
  panel.addView(section("ГОТОВЫЕ ЦВЕТА"))
  val swatches=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER}
  val wheel=ColorWheelView(this,selectedColor)
  val hex=EditText(this).apply{hint="#RRGGBB";setSingleLine();textSize=14f;setTextColor(Color.WHITE);setHintTextColor(0xFF777788.toInt());setPadding(dp(12),0,dp(12),0);inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS;rounded(this,0xFF242430.toInt(),12f)}
  val widgetMaterialYouSwitch=GlassControls.switch(this, uiAccent()).apply {
   text="Использовать цвет обоев Android"
   setTextColor(Color.WHITE)
   isChecked=widgetMaterialYou
   isEnabled=selectedWidgetStyle!="winter"
  }
  fun refreshPreview() {
   val c=if(selectedWidgetStyle=="winter") 0xFF8DE8F4.toInt() else if(widgetMaterialYou) systemMaterialAccent() else if(customChosen) selectedColor else colors[keys.indexOf(selectedTheme).coerceAtLeast(0)]
   preview.background=if(glassEnabled) LiquidGlassDrawable(Color.argb(175,Color.red(c),Color.green(c),Color.blue(c)),dp(radiusPreview).toFloat(),opacityPreview,c,selectedWidgetStyle=="winter")
    else android.graphics.drawable.GradientDrawable().apply{setColor(Color.argb(opacityPreview*255/100,Color.red(c),Color.green(c),Color.blue(c)));cornerRadius=dp(radiusPreview).toFloat()}
   previewHex.text=String.format("Цвет: #%06X  ·  %d%%  ·  %d dp",0xFFFFFF and c,opacityPreview,radiusPreview)
   if(hex.hasFocus().not()) hex.setText(String.format("#%06X",0xFFFFFF and selectedColor))
   preview.alpha=1f
  }
  fun handleWidgetStyleChange(checkedId:Int) {
   val requested=when(checkedId){8001->"compact";8002->"focus";8003->"winter";else->"classic"}
   if(requested=="focus" && !PremiumManager.isActive(this)) {
    val previousId=when(selectedWidgetStyle){"compact"->8001;"focus"->8002;"winter"->8003;else->8000}
    widgetStyleGroup.setOnCheckedChangeListener(null)
    widgetStyleGroup.check(previousId)
    widgetStyleGroup.setOnCheckedChangeListener { _, id -> handleWidgetStyleChange(id) }
    PremiumGate.requirePremium(this,PremiumFeature.PREMIUM_WIDGETS) {
     widgetStyleGroup.check(8002)
    }
    return
   }
   selectedWidgetStyle=requested
   if(selectedWidgetStyle=="winter" && widgetMaterialYouSwitch.isChecked) widgetMaterialYouSwitch.isChecked=false
   widgetMaterialYouSwitch.isEnabled=selectedWidgetStyle!="winter"
   refreshPreview()
  }
  widgetStyleGroup.setOnCheckedChangeListener { _, checkedId -> handleWidgetStyleChange(checkedId) }
  widgetMaterialYouSwitch.setOnCheckedChangeListener { _, checked ->
   if(checked && !PremiumManager.isActive(this)) {
    widgetMaterialYouSwitch.isChecked=false
    PremiumGate.requirePremium(this,PremiumFeature.PREMIUM_WIDGETS) {
     widgetMaterialYouSwitch.isChecked=true
    }
    return@setOnCheckedChangeListener
   }
   widgetMaterialYou=checked
   if(checked) {
    selectedTheme="custom"
    selectedColor=systemMaterialAccent()
    customChosen=true
    wheel.setSelectedColorFromOutside(selectedColor)
   }
   refreshPreview()
  }
  panel.addView(section("MATERIAL YOU · ЦВЕТ ОБОЕВ"))
  panel.addView(widgetMaterialYouSwitch)
  names.forEachIndexed{index,name->
   val chip=TextView(this).apply{text="●";textSize=20f;gravity=Gravity.CENTER;setTextColor(colors[index]);setPadding(dp(8),dp(6),dp(8),dp(6));contentDescription=name;setOnClickListener{widgetMaterialYouSwitch.isChecked=false;selectedTheme=keys[index];selectedColor=colors[index];customChosen=false;wheel.setSelectedColorFromOutside(selectedColor);refreshPreview();for(i in 0 until swatches.childCount){swatches.getChildAt(i).alpha=if(i==index)1f else 0.55f}}}
   swatches.addView(chip,LinearLayout.LayoutParams(0,dp(46),1f))
   chip.alpha=if(selectedTheme==keys[index]&&!customChosen)1f else 0.55f
  }
  panel.addView(swatches)
  panel.addView(section("СВОЙ ЦВЕТ · ПОВЕРНИ КРУГ"))
  panel.addView(wheel,LinearLayout.LayoutParams(-1,dp(220)))
  wheel.onColorChanged={c->
   if(!PremiumManager.isActive(this)) {
    PremiumGate.requirePremium(this,PremiumFeature.PREMIUM_WIDGETS) {
     widgetMaterialYouSwitch.isChecked=false
     selectedColor=c;selectedTheme="custom";customChosen=true;refreshPreview()
    }
   } else {
    widgetMaterialYouSwitch.isChecked=false
    selectedColor=c;selectedTheme="custom";customChosen=true;refreshPreview()
   }
  }
  val hexRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
  val hexApply=Button(this).apply{text="Применить";textSize=12f;setTextColor(Color.WHITE);setBackgroundColor(0xFF41417A.toInt());setOnClickListener{
   val raw=hex.text.toString().trim().removePrefix("#")
   try {
    if(!raw.matches(Regex("[0-9A-Fa-f]{6}"))) throw IllegalArgumentException()
    val applyColor={
     widgetMaterialYouSwitch.isChecked=false
     selectedColor=Color.parseColor("#$raw");selectedTheme="custom";customChosen=true
     refreshPreview();wheel.setSelectedColorFromOutside(selectedColor)
    }
    PremiumGate.requirePremium(this@MainActivity,PremiumFeature.PREMIUM_WIDGETS,applyColor)
   } catch(_:Exception){Toast.makeText(this@MainActivity,"Введи цвет в формате #RRGGBB",Toast.LENGTH_SHORT).show()}
  }}
  hexRow.addView(hex,LinearLayout.LayoutParams(0,dp(46),1f).apply{marginEnd=dp(8)});hexRow.addView(hexApply,LinearLayout.LayoutParams(-2,dp(46)))
  panel.addView(hexRow);refreshPreview()
  panel.addView(section("ЭФФЕКТ ФОНА"))
  val widgetOpacityValue=label("Непрозрачность фона: $opacityPreview%",11f,0xFFB8B8C8.toInt())
  val widgetOpacity=GlassControls.seekBar(this, uiAccent()).apply{
   max=100;progress=opacityPreview
   setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
    override fun onProgressChanged(seekBar:SeekBar?,progress:Int,fromUser:Boolean){opacityPreview=progress;widgetOpacityValue.text="Непрозрачность фона: $progress%";refreshPreview()}
    override fun onStartTrackingTouch(seekBar:SeekBar?){}
    override fun onStopTrackingTouch(seekBar:SeekBar?){}
   })
  }
  panel.addView(widgetOpacityValue);panel.addView(widgetOpacity,LinearLayout.LayoutParams(-1,dp(72)))
  val widgetRadiusValue=label("Скругление углов: $radiusPreview dp",11f,0xFFB8B8C8.toInt())
  val widgetRadius=GlassControls.seekBar(this, uiAccent()).apply{
   max=40;progress=radiusPreview
   setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
    override fun onProgressChanged(seekBar:SeekBar?,progress:Int,fromUser:Boolean){radiusPreview=progress;widgetRadiusValue.text="Скругление углов: $progress dp";refreshPreview()}
    override fun onStartTrackingTouch(seekBar:SeekBar?){}
    override fun onStopTrackingTouch(seekBar:SeekBar?){}
   })
  }
  panel.addView(widgetRadiusValue);panel.addView(widgetRadius,LinearLayout.LayoutParams(-1,dp(72)))
  val glassRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(12),dp(8),dp(8),dp(8));rounded(this,0xFF1D1D28.toInt(),14f)}
  val glassText=label("Жидкое стекло\nПолупрозрачный фон",14f,Color.WHITE,true)
  val glass=GlassControls.switch(this, uiAccent()).apply{isChecked=glassEnabled;setOnCheckedChangeListener{_,checked->glassEnabled=checked;refreshPreview()}}
  glassRow.addView(glassText,LinearLayout.LayoutParams(0,-2,1f));glassRow.addView(glass);panel.addView(glassRow)
  val photoButton=glassButton(if(prefs.getString("widget_background_uri",null).isNullOrBlank()) "▧  Выбрать фото из галереи · PREMIUM" else "▧  Изменить фото фона · PREMIUM",true).apply{
   setOnClickListener {
    PremiumGate.requirePremium(this@MainActivity,PremiumFeature.PREMIUM_WIDGETS) {
     val pick=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="image/*";addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)}
     try { startActivityForResult(pick,9401) }
     catch(_:Exception) { Toast.makeText(this@MainActivity,"Не удалось открыть галерею",Toast.LENGTH_SHORT).show() }
    }
   }
  }
  panel.addView(section("СВОЁ ФОТО НА ФОНЕ · PREMIUM"))
  panel.addView(label("Загрузи личное фото — оно будет отображаться вместо стандартного фона. Настрой затемнение, чтобы текст расписания оставался читаемым.",10f,0xFF9FA9BC.toInt()))
  panel.addView(photoButton,LinearLayout.LayoutParams(-1,dp(46)))
  val photoOpacity=GlassControls.seekBar(this, uiAccent()).apply{
   max=75;progress=prefs.getInt("widget_background_dim",42).coerceIn(0,75)
   isEnabled=PremiumManager.isActive(this@MainActivity)
   alpha=if(isEnabled) 1f else 0.55f
   setOnTouchListener { _, event ->
    if(event.action==android.view.MotionEvent.ACTION_DOWN && !PremiumManager.isActive(this@MainActivity)) {
     PremiumGate.requirePremium(this@MainActivity,PremiumFeature.PREMIUM_WIDGETS) {}
     true
    } else false
   }
  }
  panel.addView(label("Затемнение фото — чтобы расписание оставалось читаемым",11f,0xFFB8B8C8.toInt()))
  panel.addView(photoOpacity,LinearLayout.LayoutParams(-1,dp(72)))
  val clearPhoto=glassButton("Убрать фото").apply{setOnClickListener{
   val imageName=targetId?.let{"widget_background_image_$it"} ?: "widget_background_image"
   getFileStreamPath(imageName).delete()
   prefs.edit().remove("widget_background_uri").apply()
   visibility=android.view.View.GONE
   ScheduleWidget.updateAll(this@MainActivity)
   Toast.makeText(this@MainActivity,"Фото убрано",Toast.LENGTH_SHORT).show()
  }}
  val savedPhotoName=targetId?.let{"widget_background_image_$it"} ?: "widget_background_image"
  val hasSavedPhoto=!prefs.getString("widget_background_uri",null).isNullOrBlank() && getFileStreamPath(savedPhotoName).exists()
  clearPhoto.visibility=if(hasSavedPhoto) android.view.View.VISIBLE else android.view.View.GONE
  widgetPhotoClearButton=clearPhoto
  panel.addView(clearPhoto,LinearLayout.LayoutParams(-1,dp(42)))
  panel.addView(section("ВИДЕО НА ФОНЕ ВИДЖЕТА"))
  val videoStatus=label(
   if(prefs.getBoolean("widget_video_enabled",false)) "Видео установлено · бесшумный цикл" else "Видео не выбрано",
   11f,0xFFB8B8C8.toInt()
  )
  widgetVideoStatus=videoStatus
  panel.addView(videoStatus)
  panel.addView(label("Используется короткий фрагмент до 2,9 секунды. Звук не воспроизводится; кадры повторяются по кругу.",10f,0xFF9FA9BC.toInt()))
  val videoButton=glassButton(
   if(prefs.getBoolean("widget_video_enabled",false)) "▣  Изменить видео" else "▣  Выбрать видео",
   true
  ).apply{
   setOnClickListener {
    PremiumGate.requirePremium(this@MainActivity,PremiumFeature.LIVE_BACKGROUNDS) {
     val pick=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
      addCategory(Intent.CATEGORY_OPENABLE)
      type="video/*"
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
     }
     try { startActivityForResult(pick,9402) }
     catch(_:Exception) { Toast.makeText(this@MainActivity,"Не удалось открыть выбор видео",Toast.LENGTH_SHORT).show() }
    }
   }
  }
  panel.addView(videoButton,LinearLayout.LayoutParams(-1,dp(46)))
  val clearVideo=glassButton("Убрать видео").apply{
   visibility=if(prefs.getBoolean("widget_video_enabled",false)) android.view.View.VISIBLE else android.view.View.GONE
   setOnClickListener {
    WidgetVideoBackground.clear(this@MainActivity,targetId)
    prefs.edit().putBoolean("widget_video_enabled",false).remove("widget_video_frame_count").remove("widget_video_duration_ms").apply()
    videoStatus.text="Видео не выбрано"
    visibility=android.view.View.GONE
    ScheduleWidget.updateAll(this@MainActivity)
    Toast.makeText(this@MainActivity,"Видео удалено с фона виджета",Toast.LENGTH_SHORT).show()
   }
  }
  widgetVideoClearButton=clearVideo
  panel.addView(clearVideo,LinearLayout.LayoutParams(-1,dp(42)))
  val copyWidgetLogs=glassButton("Скопировать диагностические логи").apply{
   setOnClickListener{
    val logs=WidgetDebugLog.export(this@MainActivity)
    val clipboard=getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("School Widget diagnostics",logs))
    Toast.makeText(this@MainActivity,"Логи скопированы. Вставь их сюда сообщением.",Toast.LENGTH_LONG).show()
   }
  }
  panel.addView(copyWidgetLogs,LinearLayout.LayoutParams(-1,dp(44)))
  val sidePanelSwitch=GlassControls.switch(this, uiAccent()).apply{text="Показывать блок «Сейчас / Дальше»";setTextColor(Color.WHITE);isChecked=prefs.getBoolean("widget_show_side_panel",true)}
  val dateSwitch=GlassControls.switch(this, uiAccent()).apply{text="Показывать дату и день недели";setTextColor(Color.WHITE);isChecked=prefs.getBoolean("widget_show_date",true)}
  val dotsSwitch=GlassControls.switch(this, uiAccent()).apply{text="Показывать точки недели";setTextColor(Color.WHITE);isChecked=prefs.getBoolean("widget_show_dots",true)}
  panel.addView(section("ЭЛЕМЕНТЫ ВИДЖЕТА"));panel.addView(sidePanelSwitch);panel.addView(dateSwitch);panel.addView(dotsSwitch)
  panel.addView(section("РАЗМЕР ТЕКСТА"))
  val sizeGroup=RadioGroup(this).apply{orientation=RadioGroup.HORIZONTAL}
  arrayOf("Маленький","Обычный","Крупный").forEachIndexed{index,name->
   sizeGroup.addView(GlassControls.radioButton(this, uiAccent()).apply{text=name;textSize=11f;setTextColor(Color.WHITE);id=3000+index;isChecked=index==selectedTextSize;buttonTintList=android.content.res.ColorStateList.valueOf(0xFF9B83FF.toInt())})
  }
  panel.addView(sizeGroup)
  val scroll=ScrollView(this).apply{isFillViewport=false;addView(panel)}
  val dialog=AlertDialog.Builder(this).setTitle("Настройка виджета").setView(scroll).setNeutralButton("По умолчанию",null).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create()
  dialog.setOnShowListener{
   keepDialogButtonsInline(dialog,true)
   dialog.window?.setLayout((resources.displayMetrics.widthPixels-dp(32)).coerceAtMost(dp(520)),android.view.WindowManager.LayoutParams.WRAP_CONTENT)
   dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener{
    AlertDialog.Builder(this).setTitle("Сбросить оформление виджета?").setMessage("Цвет, прозрачность, размер текста и элементы вернутся к исходным значениям. Расписание не изменится.").setNegativeButton("Отмена",null).setPositiveButton("Сбросить"){_,_->
     WidgetVideoBackground.clear(this,targetId)
     if(targetId!=null) prefs.edit().clear().apply() else prefs.edit().remove("widget_theme").remove("widget_custom_color_value").remove("widget_custom_color").remove("widget_glass").remove("widget_text_size").remove("widget_show_side_panel").remove("widget_show_date").remove("widget_show_dots").remove("widget_style").remove("widget_background_uri").remove("widget_background_dim").remove("widget_opacity").remove("widget_corner_radius").remove("widget_material_you").remove("widget_video_enabled").remove("widget_video_frame_count").remove("widget_video_duration_ms").apply()
     dialog.dismiss();ScheduleWidget.updateAll(this);Toast.makeText(this,"Оформление виджета сброшено",Toast.LENGTH_SHORT).show()
    }.show()
   }
   dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
   val editor=prefs.edit()
   editor.putString("widget_theme",if(customChosen) "custom" else selectedTheme)
   if(customChosen) editor.putInt("widget_custom_color_value",selectedColor).putString("widget_custom_color",String.format("#%06X",0xFFFFFF and selectedColor))
   editor.putBoolean("instance_configured",targetId!=null).putBoolean("widget_material_you",widgetMaterialYouSwitch.isChecked).putInt("widget_opacity",widgetOpacity.progress).putInt("widget_corner_radius",widgetRadius.progress).putBoolean("widget_glass",glassEnabled).putInt("widget_text_size",(sizeGroup.checkedRadioButtonId-3000).coerceIn(0,2))
    .putBoolean("widget_show_side_panel",sidePanelSwitch.isChecked).putBoolean("widget_show_date",dateSwitch.isChecked).putBoolean("widget_show_dots",dotsSwitch.isChecked).putInt("widget_background_dim",photoOpacity.progress).putString("widget_style",when(widgetStyleGroup.checkedRadioButtonId){8001->"compact";8002->"focus";8003->"winter";else->"classic"}).apply()
   ScheduleWidget.updateAll(this);Toast.makeText(this,"Настройки виджета сохранены",Toast.LENGTH_SHORT).show();dialog.dismiss()
  }}
  dialog.show()
 }


 private fun showAppAppearance() {
  val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(8),dp(18),dp(18))}
  fun heading(t:String)=label(t,11f,0xFFB8A9FF.toInt(),true).apply{setPadding(0,dp(14),0,dp(8))}
  val preview=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(15),dp(16),dp(15));background=glassBackground(0x44FFFFFF,20f)}
  var previewWinterEnabled=winterTheme
  val refreshPreview={
   val savedWinterTheme=winterTheme
   winterTheme=previewWinterEnabled
   val previewBackground=glassBackground(if(winterTheme) uiAccent() else appAccent,20f)
   val previewForeground=if(winterTheme) WinterSnowCapDrawable(resources.displayMetrics.density,20f) else null
   winterTheme=savedWinterTheme
   preview.background=previewBackground
   preview.foreground=previewForeground
   preview.alpha=1f;preview.invalidate()
  }
  preview.addView(label("SCHOOL WIDGET",10f,0xFFC9C0FF.toInt(),true))
  preview.addView(label("Предпросмотр стекла",18f,Color.WHITE,true),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(7)})
  preview.addView(label("Полупрозрачные карточки и мягкие блики",12f,0xFFD4D7E5.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(4)})
  panel.addView(heading("ПРЕДПРОСМОТР"));panel.addView(preview)
  panel.addView(heading("MATERIAL YOU · ANDROID 12+"))
  val materialYouSwitch=GlassControls.switch(this, uiAccent()).apply{
   text="Использовать системные цвета телефона"
   setTextColor(Color.WHITE)
   isChecked=appMaterialYou
  }
  materialYouSwitch.setOnCheckedChangeListener { _, checked -> appMaterialYou=checked;refreshPreview() }
  panel.addView(materialYouSwitch)
  panel.addView(label("Акцент приложения будет подстраиваться под цветовую палитру Android. На старых версиях Android останется выбранный цвет.",11f,0xFFB7C0D3.toInt()))
  panel.addView(heading("АКЦЕНТНЫЙ ЦВЕТ"))
  val wheel=ColorWheelView(this,appAccent)
  val colors=intArrayOf(0xFF9B83FF.toInt(),0xFF53B7E8.toInt(),0xFF52C7A5.toInt(),0xFFFFB45E.toInt(),0xFFFF7896.toInt(),0xFFE6EAF5.toInt())
  val colorNames=arrayOf("Лавандовый","Голубой","Мятный","Янтарный","Розовый","Серебро")
  val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER}
  colors.forEachIndexed{idx,c->
   val chip=TextView(this).apply{text="●";textSize=24f;gravity=Gravity.CENTER;setTextColor(c);contentDescription=colorNames[idx];setOnClickListener{appAccent=c;wheel.setSelectedColorFromOutside(c);refreshPreview()}}
   row.addView(chip,LinearLayout.LayoutParams(0,dp(48),1f))
  }
  panel.addView(row)
  panel.addView(heading("СВОЙ ЦВЕТ · ЦВЕТОВОЙ КРУГ"))
  panel.addView(wheel,LinearLayout.LayoutParams(-1,dp(205)))
  wheel.onColorChanged={c->appAccent=c;refreshPreview()}
  panel.addView(heading("СЕЗОННОЕ ОФОРМЛЕНИЕ"))
  val winterSwitch=GlassControls.switch(this, uiAccent()).apply{text="❄ Зимняя сказка";setTextColor(Color.WHITE);isChecked=winterTheme}
  panel.addView(winterSwitch)
  val snowfallSwitch=GlassControls.switch(this, uiAccent()).apply{text="Падающий снег поверх интерфейса";setTextColor(Color.WHITE);isChecked=winterSnowfallEnabled}
  panel.addView(snowfallSwitch)
  panel.addView(label("Морозное стекло, ледяные контуры, снежные шапки на кнопках и карточках и живой снег на всём экране.",11f,0xFFB7C0D3.toInt()))
  winterSwitch.setOnCheckedChangeListener { _, checked ->
   previewWinterEnabled=checked
   refreshPreview()
  }
  panel.addView(heading("ЭФФЕКТЫ ПРИЛОЖЕНИЯ"))
  val appGlassSwitch=GlassControls.switch(this, uiAccent()).apply { text="Жидкое стекло в приложении";setTextColor(Color.WHITE);isChecked=appGlassEnabled }
  panel.addView(appGlassSwitch)
  panel.addView(heading("ПРОЗРАЧНОСТЬ СТЕКЛА"))
  val glassValue=label("$appGlassOpacity%",13f,Color.WHITE,true)
  val glassSlider=GlassControls.seekBar(this, uiAccent()).apply{max=70;progress=appGlassOpacity-15;setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
   override fun onProgressChanged(seekBar:SeekBar?,progress:Int,fromUser:Boolean){appGlassOpacity=progress+15;glassValue.text="$appGlassOpacity%";refreshPreview()}
   override fun onStartTrackingTouch(seekBar:SeekBar?){}
   override fun onStopTrackingTouch(seekBar:SeekBar?){}
  })}
  panel.addView(glassValue);panel.addView(glassSlider,LinearLayout.LayoutParams(-1,dp(72)))
  panel.addView(heading("ФОН ПРИЛОЖЕНИЯ"))
  val bgGroup=RadioGroup(this).apply{orientation=RadioGroup.VERTICAL}
  arrayOf("Ночной космос","Холодный океан","Фиолетовый сумрак").forEachIndexed{idx,t->
   bgGroup.addView(GlassControls.radioButton(this, uiAccent()).apply{text=t;setTextColor(Color.WHITE);buttonTintList=android.content.res.ColorStateList.valueOf(appAccent);id=5000+idx;isChecked=appBackground==idx})
  }
  panel.addView(bgGroup)
  panel.addView(heading("СВОЁ ФОТО НА ФОНЕ"))
  val appPhotoFile=getFileStreamPath("app_background_photo.jpg")
  appBackgroundPhotoStatus=label(
   if(appPhotoFile.isFile) "Собственное фото установлено" else "Фото не выбрано",
   11f,0xFFB7C0D3.toInt()
  )
  panel.addView(appBackgroundPhotoStatus)
  val appPhotoButton=glassButton(
   if(appPhotoFile.isFile) "▧  Изменить фото фона" else "▧  Выбрать фото фона",
   true
  ).apply{
   setOnClickListener {
    val pick=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
     addCategory(Intent.CATEGORY_OPENABLE)
     type="image/*"
     addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try { startActivityForResult(pick,9403) }
    catch(_:Exception) { Toast.makeText(this@MainActivity,"Не удалось открыть выбор фото",Toast.LENGTH_SHORT).show() }
   }
  }
  panel.addView(appPhotoButton,LinearLayout.LayoutParams(-1,dp(46)))
  val clearAppPhoto=glassButton("Убрать своё фото").apply{
   visibility=if(appPhotoFile.isFile) android.view.View.VISIBLE else android.view.View.GONE
   setOnClickListener {
    appPhotoFile.delete()
    appBackgroundPhotoView?.setImageDrawable(null)
    appBackgroundPhotoView?.visibility=android.view.View.GONE
    appBackgroundPhotoStatus?.text="Фото не выбрано"
    appPhotoClearButton?.visibility=android.view.View.GONE
    visibility=android.view.View.GONE
    Toast.makeText(this@MainActivity,"Фото фона приложения удалено",Toast.LENGTH_SHORT).show()
   }
  }
  appPhotoClearButton=clearAppPhoto
  panel.addView(clearAppPhoto,LinearLayout.LayoutParams(-1,dp(42)))
  panel.addView(heading("РАЗМЕР ТЕКСТА ПРИЛОЖЕНИЯ"))
  val appTextValue=label("${(appTextScale*100).toInt()}%",13f,Color.WHITE,true)
  val appTextSlider=GlassControls.seekBar(this, uiAccent()).apply{max=30;progress=((appTextScale-0.9f)*100).toInt().coerceIn(0,30);setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
   override fun onProgressChanged(seekBar:SeekBar?,progress:Int,fromUser:Boolean){appTextScale=0.9f+progress/100f;appTextValue.text="${(appTextScale*100).toInt()}%";refreshPreview()}
   override fun onStartTrackingTouch(seekBar:SeekBar?){}
   override fun onStopTrackingTouch(seekBar:SeekBar?){}
  })}
  panel.addView(appTextValue);panel.addView(appTextSlider,LinearLayout.LayoutParams(-1,dp(72)))
  panel.addView(heading("АНИМАЦИИ"))
  val animationsSwitch=GlassControls.switch(this, uiAccent()).apply{text="Плавные переходы и эффекты";setTextColor(Color.WHITE);isChecked=appAnimations}
  panel.addView(animationsSwitch)
  panel.addView(heading("СКРУГЛЕНИЕ КАРТОЧЕК"))
  val cornerGroup=RadioGroup(this).apply{orientation=RadioGroup.HORIZONTAL}
  arrayOf("Мягкое","Обычное","Сильное").forEachIndexed{idx,t->cornerGroup.addView(GlassControls.radioButton(this, uiAccent()).apply{text=t;textSize=12f;setTextColor(Color.WHITE);buttonTintList=android.content.res.ColorStateList.valueOf(appAccent);id=6000+idx;isChecked=appCornerStyle==idx})}
  panel.addView(cornerGroup)
  panel.addView(heading("ПЛОТНОСТЬ ИНТЕРФЕЙСА"))
  val compactSwitch=GlassControls.switch(this, uiAccent()).apply{text="Компактные карточки";setTextColor(Color.WHITE);isChecked=appCompact}
  panel.addView(compactSwitch)
  val scroll=ScrollView(this).apply{addView(panel)}
  val dialog=AlertDialog.Builder(this).setTitle("Оформление приложения").setView(scroll).setNeutralButton("По умолчанию",null).setNegativeButton("Отмена",null).setPositiveButton("Применить",null).create()
  dialog.setOnShowListener{
   keepDialogButtonsInline(dialog,true)
   dialog.window?.setLayout((resources.displayMetrics.widthPixels-dp(32)).coerceAtMost(dp(520)),android.view.WindowManager.LayoutParams.WRAP_CONTENT)
   dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener{
    AlertDialog.Builder(this).setTitle("Сбросить оформление приложения?").setMessage("Цвета, фон, размеры и эффекты приложения вернутся к исходным. Уроки и настройки виджета останутся без изменений.").setNegativeButton("Отмена",null).setPositiveButton("Сбросить"){_,_->
     appAccent=0xFF9B83FF.toInt();appMaterialYou=false;appGlassOpacity=42;appGlassEnabled=true;appBackground=0;appCompact=false;appCornerStyle=1;appTextScale=1.0f;appAnimations=true;winterTheme=true;winterSnowfallEnabled=true
     getFileStreamPath("app_background_photo.jpg").delete()
     appBackgroundPhotoStatus?.text="Фото не выбрано"
     appBackgroundPhotoStatus=null
     appPhotoClearButton?.visibility=android.view.View.GONE
     appPhotoClearButton=null
     getSharedPreferences("school_app_appearance",MODE_PRIVATE).edit().putInt("accent",appAccent).putInt("glass",appGlassOpacity).putInt("background",appBackground).putBoolean("compact",appCompact).putBoolean("app_glass_enabled",appGlassEnabled).putFloat("text_scale",appTextScale).putBoolean("animations",appAnimations).putInt("corners",appCornerStyle).putBoolean("winter_theme",winterTheme).putBoolean("winter_snowfall",winterSnowfallEnabled).putBoolean("material_you",appMaterialYou).apply()
     dialog.dismiss();updateSystemBars();buildUi();Toast.makeText(this,"Оформление приложения сброшено",Toast.LENGTH_SHORT).show()
    }.show()
   }
   dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
   appBackground=(bgGroup.checkedRadioButtonId-5000).coerceIn(0,2)
   appCornerStyle=(cornerGroup.checkedRadioButtonId-6000).coerceIn(0,2)
   appCompact=compactSwitch.isChecked
   appGlassEnabled=appGlassSwitch.isChecked
   appAnimations=animationsSwitch.isChecked
   appMaterialYou=materialYouSwitch.isChecked
   winterTheme=winterSwitch.isChecked
   winterSnowfallEnabled=snowfallSwitch.isChecked
   getSharedPreferences("school_app_appearance",MODE_PRIVATE).edit().putInt("accent",appAccent).putInt("glass",appGlassOpacity).putInt("background",appBackground).putBoolean("compact",appCompact).putBoolean("app_glass_enabled",appGlassEnabled).putFloat("text_scale",appTextScale).putBoolean("animations",appAnimations).putInt("corners",appCornerStyle).putBoolean("winter_theme",winterTheme).putBoolean("winter_snowfall",winterSnowfallEnabled).putBoolean("material_you",appMaterialYou).apply()
   updateSystemBars();buildUi();render();dialog.dismiss()
  }}
  dialog.show()
 }

 private val BACKUP_REQUEST=7315
 private val IMPORT_REQUEST=7316
 private val OCR_SCHEDULE_REQUEST=7317
 private val OCR_BELLS_REQUEST=7318

 private fun chooseOcrImage(requestCode:Int) {
  val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
   addCategory(Intent.CATEGORY_OPENABLE)
   type="image/*"
   addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  }
  try { startActivityForResult(intent,requestCode) }
  catch(_:Exception) { Toast.makeText(this,"Не удалось открыть выбор изображения",Toast.LENGTH_SHORT).show() }
 }

 @Suppress("UNUSED_PARAMETER")
 private fun recognizeSchedulePhoto(uri:Uri,requestCode:Int) {
  val progress=ProgressDialog(this).apply {
   setTitle("Распознавание")
   setMessage("Ищем на фото и предметы, и звонки. Обработка выполняется на телефоне…")
   setCancelable(false)
   show()
  }
  Thread {
   val result=try { Result.success(ScheduleOcr.recognize(this,uri)) }
    catch(e:Exception) { Result.failure<OcrPage>(e) }
   runOnUiThread {
    progress.dismiss()
    result.onSuccess { page -> showRecognizedImport(page) }
     .onFailure { error ->
      AlertDialog.Builder(this).setTitle("Не удалось распознать фото")
       .setMessage(error.message ?: "Попробуй другое, более чёткое фото.")
       .setPositiveButton("Понятно",null).show()
     }
   }
  }.start()
 }

 private fun showRecognizedImport(page:OcrPage) {
  var lessons:Map<Int,List<Lesson>> = ScheduleTextParser.parseDayRowGrid(page)
  var lessonTitle="Расписание уроков"

  if(lessons.isEmpty()) {
   lessons=ScheduleTextParser.parseDayColumnGrid(page)
  }
  if(lessons.isEmpty()) {
   val gradeSchedules=ScheduleTextParser.parseGradeColumns(page)
   if(gradeSchedules.size==1) {
    lessons=gradeSchedules.first().lessons
    lessonTitle=gradeSchedules.first().className
   } else if(gradeSchedules.size>1) {
    val names=gradeSchedules.map{it.className}.toTypedArray()
    val bellSections=ScheduleTextParser.parseBellScheduleSections(page.text)
    AlertDialog.Builder(this).setTitle("В таблице несколько классов")
     .setMessage("Выбери класс. После выбора можно будет проверить и сохранить также звонки, если они есть на этом фото.")
     .setItems(names){_,which->
      val selected=gradeSchedules.getOrNull(which) ?: return@setItems
      showCombinedOcrEditor(selected.lessons,selected.className,bellSections,page.text)
     }
     .setNegativeButton("Отмена",null).show()
    return
   }
  }
  if(lessons.isEmpty()) {
   lessons=ScheduleTextParser.parseSingleGroupTable(page)
   if(lessons.isNotEmpty()) lessonTitle="Расписание колледжа"
  }
  if(lessons.isEmpty()) {
   lessons=ScheduleTextParser.parseLessons(page.text)
   if(lessons.isNotEmpty()) lessonTitle="Распознанное расписание"
  }

  val bellSections=ScheduleTextParser.parseBellScheduleSections(page.text)
  showCombinedOcrEditor(lessons,lessonTitle,bellSections,page.text)
 }

 private fun showCombinedOcrEditor(
  lessons:Map<Int,List<Lesson>>,
  lessonTitle:String,
  bellSections:BellScheduleSections,
  recognizedText:String
 ) {
  val bellCount=bellSections.weekdays.size+bellSections.saturday.size
  val hasBellMarkers=ScheduleTextParser.hasBellScheduleMarkers(recognizedText)
  val hasBellDocument=bellCount>0 && (
   hasBellMarkers || (bellSections.hasSaturdayHeader && bellCount>=4)
  )
  if(lessons.isEmpty() && !hasBellDocument) {
   AlertDialog.Builder(this).setTitle("Не удалось распознать расписание")
    .setMessage(
     "Не удалось уверенно найти предметы или звонки. " +
      "Попробуй сфотографировать таблицу целиком, ровно и без бликов."+
      "\n\nРаспознанный текст для проверки:\n"+recognizedText.take(3000)
    )
    .setPositiveButton("Понятно",null).show()
   return
  }

  val dayNames=listOf("Понедельник","Вторник","Среда","Четверг","Пятница","Суббота","Воскресенье")
  fun formatLessons(values:Map<Int,List<Lesson>>):String=buildString {
   values.toSortedMap().forEach { (day,items)->
    append(dayNames.getOrElse(day-1){"День $day"}).append("\n")
    items.forEachIndexed { index,item->
     append(index+1).append(". ").append(item.subject)
     if(item.start.isNotBlank()) append("  ").append(item.start).append("–").append(item.end)
     if(item.cabinet.isNotBlank()) append(" · ").append(item.cabinet)
     append("\n")
    }
    append("\n")
   }
  }.trim()
  fun formatBells(values:List<Pair<String,String>>):String=
   values.mapIndexed { index,pair ->
    "${index+1} пара: ${pair.first}–${pair.second}"
   }.joinToString("\n")

  fun sectionLabel(value:String)=TextView(this).apply {
   text=value
   setTextColor(0xFFBDB0FF.toInt())
   textSize=13f
   setTypeface(null,android.graphics.Typeface.BOLD)
   setPadding(dp(4),dp(10),dp(4),dp(5))
  }
  fun editor(value:String):EditText=EditText(this).apply {
   setText(value)
   setTextColor(Color.WHITE)
   setHintTextColor(0xFF8993AA.toInt())
   textSize=15f
   minLines=3
   maxLines=9
   inputType=android.text.InputType.TYPE_CLASS_TEXT or
    android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
    android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
   gravity=Gravity.TOP or Gravity.START
   setPadding(dp(12),dp(8),dp(12),dp(8))
   background=glassBackground(0x33FFFFFF,12f)
   isVerticalScrollBarEnabled=true
  }

  val originalLessons=formatLessons(lessons)
  val lessonEditor=if(lessons.isNotEmpty()) editor(originalLessons) else null
  val weekdayEditor=if(hasBellDocument && bellSections.weekdays.isNotEmpty())
   editor(formatBells(bellSections.weekdays)) else null
  val saturdayEditor=if(hasBellDocument && bellSections.saturday.isNotEmpty())
   editor(formatBells(bellSections.saturday)) else null

  val totalLessons=lessons.values.sumOf { it.size }
  val subjectLabel=if(lessonTitle=="Расписание уроков") "ПРЕДМЕТЫ" else "ПРЕДМЕТЫ · "+lessonTitle
  val summaryParts=mutableListOf<String>()
  if(lessons.isNotEmpty()) summaryParts.add("${lessons.size} дней · $totalLessons занятий")
  if(hasBellDocument) {
   if(weekdayEditor!=null) summaryParts.add("${bellSections.weekdays.size} будничных звонков")
   if(saturdayEditor!=null) summaryParts.add("${bellSections.saturday.size} субботних звонков")
  }
  val summary=TextView(this).apply {
   text=summaryParts.joinToString("  •  ")
   setTextColor(0xFFB7A7FF.toInt())
   textSize=13f
   setPadding(dp(4),dp(4),dp(4),dp(8))
  }

  val content=LinearLayout(this).apply {
   orientation=LinearLayout.VERTICAL
   setPadding(dp(14),dp(6),dp(14),dp(12))
   addView(summary,LinearLayout.LayoutParams(-1,-2))
   if(lessonEditor!=null) {
    addView(sectionLabel(subjectLabel))
    addView(lessonEditor,LinearLayout.LayoutParams(-1,dp(210)))
   } else {
    addView(sectionLabel(subjectLabel))
    addView(TextView(this@MainActivity).apply {
     text="На этом фото предметы не распознаны. Существующее расписание не изменится."
     setTextColor(0xFFCCD2E0.toInt());textSize=13f
    })
   }

   addView(sectionLabel("ЗВОНКИ"))
   if(!hasBellDocument) {
    addView(TextView(this@MainActivity).apply {
     text="Звонки на фото не обнаружены. Сохранённые звонки останутся без изменений."
     setTextColor(0xFFCCD2E0.toInt());textSize=13f
    })
   } else {
    if(weekdayEditor!=null) {
     addView(TextView(this@MainActivity).apply {
      text="БУДНИ (ПН–ПТ)";setTextColor(Color.WHITE);textSize=12f
     })
     addView(weekdayEditor,LinearLayout.LayoutParams(-1,dp(120)))
    }
    if(saturdayEditor!=null) {
     addView(TextView(this@MainActivity).apply {
      text="СУББОТА";setTextColor(Color.WHITE);textSize=12f
     },LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(10)})
     addView(saturdayEditor,LinearLayout.LayoutParams(-1,dp(120)))
    }
    if(weekdayEditor==null && saturdayEditor==null) {
     addView(TextView(this@MainActivity).apply {
      text="Найдены заголовки звонков, но интервалы времени прочитать не удалось."
      setTextColor(0xFFCCD2E0.toInt());textSize=13f
     })
    }
   }
  }

  val scroll=ScrollView(this).apply {
   isFillViewport=true
   addView(content,android.widget.FrameLayout.LayoutParams(-1,-2))
  }
  val dialog=AlertDialog.Builder(this)
   .setTitle("Проверь распознанное")
   .setView(scroll)
   .setNegativeButton("Отмена",null)
   .setPositiveButton("Сохранить найденное",null)
   .create()
  dialog.setOnShowListener {
   dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
    val correctedLessons=when {
     lessonEditor==null -> emptyMap()
     lessonEditor.text.toString()==originalLessons -> lessons
     else -> ScheduleTextParser.parseLessons(lessonEditor.text.toString())
    }
    if(lessonEditor!=null && correctedLessons.isEmpty()) {
     Toast.makeText(this,"Проверь раздел предметов: не удалось разобрать изменённый текст",Toast.LENGTH_LONG).show()
     return@setOnClickListener
    }

    val checkedWeekdays=weekdayEditor?.let {
     ScheduleTextParser.parseBellTimes(it.text.toString())
    }
    val checkedSaturday=saturdayEditor?.let {
     ScheduleTextParser.parseBellTimes(it.text.toString())
    }
    if(weekdayEditor!=null && checkedWeekdays.isNullOrEmpty()) {
     Toast.makeText(this,"Проверь интервалы звонков для будней",Toast.LENGTH_LONG).show()
     return@setOnClickListener
    }
    if(saturdayEditor!=null && checkedSaturday.isNullOrEmpty()) {
     Toast.makeText(this,"Проверь интервалы звонков для субботы",Toast.LENGTH_LONG).show()
     return@setOnClickListener
    }

    correctedLessons.forEach { (day,items) ->
     data[day]=items.toMutableList()
    }
    val prefs=getSharedPreferences("school_college_bells",MODE_PRIVATE)
    val prefsEditor=prefs.edit()
    checkedWeekdays?.let { values ->
     prefsEditor.putString("weekday_bells",formatBells(values))
    }
    checkedSaturday?.let { values ->
     prefsEditor.putString("saturday_bells",formatBells(values))
    }
    prefsEditor.apply()

    persist()
    render()
    val savedLessons=if(lessonEditor!=null) correctedLessons.values.sumOf{it.size} else 0
    val savedBells=(checkedWeekdays?.size?:0)+(checkedSaturday?.size?:0)
    Toast.makeText(
     this,
     "Сохранено: $savedLessons занятий и $savedBells интервалов звонков",
     Toast.LENGTH_LONG
    ).show()
    dialog.dismiss()
   }
  }
  dialog.show()
 }

 private fun showRecognizedLessons(page:OcrPage) {
  val dayRowGrid=ScheduleTextParser.parseDayRowGrid(page)
  if(dayRowGrid.isNotEmpty()) {
   showLessonEditor(dayRowGrid,"Проверь расписание по ячейкам")
   return
  }

  val dayColumnGrid=ScheduleTextParser.parseDayColumnGrid(page)
  if(dayColumnGrid.isNotEmpty()) {
   showLessonEditor(dayColumnGrid,"Проверь расписание по столбцам")
   return
  }

  val gradeSchedules=ScheduleTextParser.parseGradeColumns(page)
  if(gradeSchedules.isNotEmpty()) {
   if(gradeSchedules.size==1) {
    showLessonEditor(gradeSchedules.first().lessons,gradeSchedules.first().className)
   } else {
    val names=gradeSchedules.map{it.className}.toTypedArray()
    AlertDialog.Builder(this).setTitle("В таблице несколько классов")
     .setMessage("Выбери свой класс. В расписание попадёт только его столбец.")
     .setItems(names){_,which->
      val selected=gradeSchedules.getOrNull(which) ?: return@setItems
      showLessonEditor(selected.lessons,selected.className)
     }
     .setNegativeButton("Отмена",null).show()
   }
   return
  }

  val collegeTable=ScheduleTextParser.parseSingleGroupTable(page)
  if(collegeTable.isNotEmpty()) {
   showLessonEditor(collegeTable,"Расписание колледжа")
   return
  }

  val parsed=ScheduleTextParser.parseLessons(page.text)
  if(parsed.isEmpty()) {
   AlertDialog.Builder(this).setTitle("Не получилось разобрать расписание")
    .setMessage("Не удалось уверенно определить дни и отдельные предметы. Попробуй сфотографировать таблицу ровно, целиком и без бликов.\n\nРаспознанный текст для проверки:\n"+page.text.take(3000))
    .setPositiveButton("Понятно",null).show()
   return
  }
  showLessonEditor(parsed,"Проверь распознанное расписание")
 }

 private fun showLessonEditor(parsed:Map<Int,List<Lesson>>,title:String) {
  val dayNames=listOf("Понедельник","Вторник","Среда","Четверг","Пятница","Суббота","Воскресенье")
  fun formatLessons(values:Map<Int,List<Lesson>>):String = buildString {
   values.toSortedMap().forEach { (day,lessons) ->
    append(dayNames.getOrElse(day-1){"День $day"}).append("\n")
    lessons.forEachIndexed { index,lesson ->
     append(index+1).append(". ")
     if(lesson.start.isNotBlank()) append(lesson.start).append("–").append(lesson.end).append("  ")
     append(lesson.subject)
     if(lesson.cabinet.isNotBlank()) append(" · ").append(lesson.cabinet)
     append("\n")
    }
    append("\n")
   }
  }.trim()

  val originalText=formatLessons(parsed)
  val totalLessons=parsed.values.sumOf { it.size }
  val summary=TextView(this).apply {
   text="Распознано: ${parsed.size} дней · $totalLessons занятий"
   setTextColor(0xFFB7A7FF.toInt())
   textSize=13f
   setPadding(dp(16),dp(10),dp(16),dp(8))
  }
  val preview=TextView(this).apply {
   text=originalText
   setTextColor(Color.WHITE)
   textSize=16f
   setPadding(dp(16),dp(8),dp(16),dp(16))
   setTextIsSelectable(true)
   gravity=Gravity.TOP or Gravity.START
   setLineSpacing(dp(2).toFloat(),1f)
  }
  val scroll=ScrollView(this).apply {
   isFillViewport=true
   setPadding(dp(4),dp(2),dp(4),dp(2))
   addView(preview,android.widget.FrameLayout.LayoutParams(-1,-2))
   background=glassBackground(0x33FFFFFF,14f)
  }
  val content=LinearLayout(this).apply {
   orientation=LinearLayout.VERTICAL
   addView(summary,LinearLayout.LayoutParams(-1,-2))
   addView(scroll,LinearLayout.LayoutParams(-1,dp(400)))
  }

  var editor:EditText?=null
  var editing=false
  var editedText=originalText
  val dialog=AlertDialog.Builder(this).setTitle(title)
   .setView(content)
   .setNegativeButton("Отмена",null)
   .setNeutralButton("Изменить",null)
   .setPositiveButton("Сохранить",null)
   .create()

  dialog.setOnShowListener {
   scroll.post { scroll.scrollTo(0,0) }

   dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
    if(!editing) {
     val field=EditText(this).apply {
      setText(editedText)
      setTextColor(Color.WHITE)
      setHintTextColor(0xFF8993AA.toInt())
      textSize=16f
      inputType=android.text.InputType.TYPE_CLASS_TEXT or
       android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
       android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
      gravity=Gravity.TOP or Gravity.START
      setPadding(dp(16),dp(8),dp(16),dp(16))
      background=glassBackground(0x33FFFFFF,14f)
     }
     editor=field
     scroll.removeAllViews()
     scroll.addView(field,android.widget.FrameLayout.LayoutParams(-1,-2))
     field.setSelection(0)
     scroll.post { scroll.scrollTo(0,0); field.scrollTo(0,0) }
     dialog.getButton(AlertDialog.BUTTON_NEUTRAL).text="Предпросмотр"
     editing=true
    } else {
     editedText=editor?.text?.toString().orEmpty()
     val field=TextView(this).apply {
      this.text=editedText
      setTextColor(Color.WHITE)
      textSize=16f
      setPadding(dp(16),dp(8),dp(16),dp(16))
      setTextIsSelectable(true)
      gravity=Gravity.TOP or Gravity.START
      setLineSpacing(dp(2).toFloat(),1f)
     }
     scroll.removeAllViews()
     scroll.addView(field,android.widget.FrameLayout.LayoutParams(-1,-2))
     scroll.post { scroll.scrollTo(0,0) }
     dialog.getButton(AlertDialog.BUTTON_NEUTRAL).text="Изменить"
     editing=false
    }
   }

   dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
    if(editing) editedText=editor?.text?.toString().orEmpty()
    val corrected=if(editedText!=originalText) {
     ScheduleTextParser.parseLessons(editedText)
    } else parsed
    if(corrected.isEmpty()) {
     Toast.makeText(this,"Расписание пустое или не удалось прочитать дни. Ничего не сохранено.",Toast.LENGTH_LONG).show()
     return@setOnClickListener
    }
    corrected.forEach{(day,lessons)->data[day]=lessons.toMutableList()}
    persist()
    render()
    Toast.makeText(this,"Сохранено: ${corrected.size} дней, ${corrected.values.sumOf{it.size}} занятий",Toast.LENGTH_LONG).show()
    dialog.dismiss()
   }
  }
  dialog.show()
 }

private fun showRecognizedBells(text:String) {
  val sections=ScheduleTextParser.parseBellScheduleSections(text)
  val weekdays=sections.weekdays
  val saturday=sections.saturday
  val prefs=getSharedPreferences("school_college_bells",MODE_PRIVATE)

  fun formatted(values:List<Pair<String,String>>) =
   values.mapIndexed { index, pair -> "${index + 1} пара: ${pair.first}–${pair.second}" }.joinToString("\n")

  fun makeEditor(initial:String):EditText = EditText(this).apply {
   setText(initial)
   setTextColor(Color.WHITE)
   setHintTextColor(0xFF8993AA.toInt())
   textSize=15f
   minLines=3
   maxLines=8
   inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
   gravity=Gravity.TOP or Gravity.START
   setPadding(dp(12),dp(8),dp(12),dp(8))
   background=glassBackground(0x33FFFFFF,12f)
  }

  fun showRecognitionError(message:String) {
   AlertDialog.Builder(this).setTitle("Не удалось разобрать звонки")
    .setMessage(message+"\n\nРаспознанный текст:\n"+text.take(2500))
    .setPositiveButton("Понятно",null).show()
  }

  if(weekdays.isEmpty() && saturday.isEmpty()) {
   showRecognitionError("На фото не найдены пары времени. Попробуй более чёткий снимок, чтобы были видны обе колонки времени.")
   return
  }

  if(weekdays.isNotEmpty() && saturday.isNotEmpty()) {
   val weekdayEditor=makeEditor(formatted(weekdays))
   val saturdayEditor=makeEditor(formatted(saturday))
   val content=LinearLayout(this).apply {
    orientation=LinearLayout.VERTICAL
    setPadding(dp(14),dp(4),dp(14),dp(4))
    addView(TextView(this@MainActivity).apply {
     setText("БУДНИ (ПН–ПТ)");setTextColor(Color.WHITE);textSize=14f
    })
    addView(weekdayEditor,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(4)})
    addView(TextView(this@MainActivity).apply {
     setText("СУББОТА");setTextColor(Color.WHITE);textSize=14f
    },LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12)})
    addView(saturdayEditor,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(4)})
   }
   val dialog=AlertDialog.Builder(this).setTitle("Проверь и сохрани звонки")
    .setView(ScrollView(this).apply{addView(content)})
    .setNegativeButton("Отмена",null)
    .setPositiveButton("Сохранить оба",null)
    .create()
   dialog.setOnShowListener {
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
     val checkedWeekdays=ScheduleTextParser.parseBellTimes(weekdayEditor.text.toString())
     val checkedSaturday=ScheduleTextParser.parseBellTimes(saturdayEditor.text.toString())
     if(checkedWeekdays.isEmpty() || checkedSaturday.isEmpty()) {
      Toast.makeText(this,"Проверь интервалы в обоих расписаниях",Toast.LENGTH_LONG).show()
      return@setOnClickListener
     }
     prefs.edit()
      .putString("weekday_bells",formatted(checkedWeekdays))
      .putString("saturday_bells",formatted(checkedSaturday))
      .apply()
     Toast.makeText(this,"Звонки для будней и субботы сохранены отдельно",Toast.LENGTH_LONG).show()
     dialog.dismiss()
    }
   }
   dialog.show()
   return
  }

  val isSaturday=sections.hasSaturdayHeader || saturday.isNotEmpty()
  val values=if(isSaturday) saturday else weekdays
  if(values.isEmpty()) {
   showRecognitionError("Заголовок субботы распознан, но интервалы после него не удалось прочитать. Я не буду записывать расписание будней вместо субботнего.")
   return
  }

  val editor=makeEditor(formatted(values))
  val dialog=AlertDialog.Builder(this)
   .setTitle(if(isSaturday) "Проверь звонки на субботу" else "Проверь звонки на будни")
   .setView(ScrollView(this).apply {
    setPadding(dp(12),dp(4),dp(12),dp(4))
    addView(editor)
   })
   .setNegativeButton("Отмена",null)
   .setPositiveButton(if(isSaturday) "Сохранить на субботу" else "Сохранить на будни",null)
   .create()
  dialog.setOnShowListener {
   dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
    val checked=ScheduleTextParser.parseBellTimes(editor.text.toString())
    if(checked.isEmpty()) {
     Toast.makeText(this,"Проверь интервалы времени",Toast.LENGTH_LONG).show()
     return@setOnClickListener
    }
    val key=if(isSaturday) "saturday_bells" else "weekday_bells"
    prefs.edit().putString(key,formatted(checked)).apply()
    Toast.makeText(this,if(isSaturday) "Звонки для субботы сохранены" else "Звонки для будней сохранены",Toast.LENGTH_LONG).show()
    dialog.dismiss()
   }
  }
  dialog.show()
 }

private fun openSourceCode() {
  try { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/Andrey12343453/SchoolWidget"))) }
  catch(_:Exception) { Toast.makeText(this,"Не удалось открыть GitHub",Toast.LENGTH_SHORT).show() }
 }
 private fun exportBackup() {
  val intent=Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
   addCategory(Intent.CATEGORY_OPENABLE)
   type="application/json"
   putExtra(Intent.EXTRA_TITLE,"school-widget-backup.json")
  }
  try { startActivityForResult(intent,BACKUP_REQUEST) }
  catch(_:Exception) { Toast.makeText(this,"Не удалось создать файл",Toast.LENGTH_SHORT).show() }
 }
 private fun importBackup() {
  val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
   addCategory(Intent.CATEGORY_OPENABLE)
   type="application/json"
   addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  }
  try { startActivityForResult(intent,IMPORT_REQUEST) }
  catch(_:Exception) { Toast.makeText(this,"Не удалось открыть выбор файла",Toast.LENGTH_SHORT).show() }
 }
 private fun importBackupFrom(uri:Uri) {
  try {
   val raw=contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use{it.readText()}
    ?: throw IllegalArgumentException("Не удалось прочитать файл")
   val root=org.json.JSONObject(raw)
   if(root.optString("format")!="school-widget-backup" || root.optInt("version")!=1)
    throw IllegalArgumentException("Это не резервная копия School Widget")
   val schedule=root.optJSONObject("lessons") ?: throw IllegalArgumentException("В файле нет расписания")
   val restored=mutableMapOf<Int,MutableList<Lesson>>()
   val timePattern=Regex("^([01]?[0-9]|2[0-3]):[0-5][0-9]$")
   for(day in 1..7) {
    val array=schedule.optJSONArray(day.toString()) ?: throw IllegalArgumentException("Нет расписания для дня $day")
    val lessons=mutableListOf<Lesson>()
    for(i in 0 until array.length()) {
     val item=array.optJSONObject(i) ?: throw IllegalArgumentException("Повреждён урок")
     val subject=item.optString("subject","").trim()
     val start=item.optString("start","")
     val end=item.optString("end","")
     val cabinet=item.optString("cabinet","")
     val weekType=item.optString("weekType","all").takeIf{it in setOf("all","numerator","denominator")} ?: "all"
     val status=item.optString("status","normal").takeIf{it in setOf("normal","cancelled","room_changed")} ?: "normal"
     val statusNote=item.optString("statusNote","")
     val noTime=start.isBlank() && end.isBlank()
     if(subject.isEmpty() || (!noTime && (!timePattern.matches(start) || !timePattern.matches(end))))
      throw IllegalArgumentException("Проверь название и время урока")
     lessons.add(Lesson(subject,start,end,cabinet,weekType,status,statusNote))
    }
    restored[day]=lessons
   }
   val appSettings=root.optJSONObject("appSettings") ?: org.json.JSONObject()
   val widgetSettings=root.optJSONObject("widgetSettings") ?: org.json.JSONObject()
   // Validate all data before changing the current schedule or preferences.
   data=restored
   fun restorePreferences(name:String,values:org.json.JSONObject) {
    val editor=getSharedPreferences(name,MODE_PRIVATE).edit().clear()
    val keys=values.keys()
    while(keys.hasNext()) {
     val key=keys.next()
     val value=values.get(key)
     when {
      key=="text_scale" && value is Number -> editor.putFloat(key,value.toFloat())
      value is Boolean -> editor.putBoolean(key,value)
      value is Int -> editor.putInt(key,value)
      value is Long -> editor.putLong(key,value)
      value is Number -> editor.putFloat(key,value.toFloat())
      value is String -> editor.putString(key,value)
      value===org.json.JSONObject.NULL -> editor.remove(key)
     }
    }
    editor.apply()
   }
   restorePreferences("school_app_appearance",appSettings)
   restorePreferences("school_widget_prefs",widgetSettings)
   // Restore widget preferences first: clearing them also clears schedule_json.
   ScheduleStore.save(this,restored.mapValues{it.value.toList()})
   loadAppAppearance()
   buildUi()
   render()
   ScheduleWidget.updateAll(this)
   Toast.makeText(this,"Уроки и настройки успешно загружены",Toast.LENGTH_LONG).show()
  } catch(e:Exception) {
   Toast.makeText(this,"Не удалось загрузить файл: ${e.localizedMessage ?: "неверный формат"}",Toast.LENGTH_LONG).show()
  }
 }
 private fun createBackupJson():String {
  val root=org.json.JSONObject()
   .put("format","school-widget-backup")
   .put("version",1)
   .put("exportedAt",System.currentTimeMillis())
  val schedule=org.json.JSONObject()
  for(day in 1..7) {
   val lessons=org.json.JSONArray()
   data[day].orEmpty().forEach { lesson ->
    lessons.put(org.json.JSONObject().put("subject",lesson.subject).put("start",lesson.start).put("end",lesson.end).put("cabinet",lesson.cabinet).put("weekType",lesson.weekType).put("status",lesson.status).put("statusNote",lesson.statusNote))
   }
   schedule.put(day.toString(),lessons)
  }
  root.put("lessons",schedule)
  fun preferences(name:String):org.json.JSONObject {
   val result=org.json.JSONObject()
   getSharedPreferences(name,MODE_PRIVATE).all.forEach { (key,value) ->
    when(value) {
     is Set<*> -> {
      val array=org.json.JSONArray()
      value.forEach { item -> if(item!=null) array.put(item.toString()) }
      result.put(key,array)
     }
     null -> result.put(key,org.json.JSONObject.NULL)
     else -> result.put(key,value)
    }
   }
   return result
  }
  root.put("appSettings",preferences("school_app_appearance"))
  root.put("widgetSettings",preferences("school_widget_prefs").apply { remove("schedule_json") })
  return root.toString(2)
 }
 private fun valid(v:String)=Regex("^([01]?[0-9]|2[0-3]):[0-5][0-9]$").matches(v)
 private fun persist(){
  if(collegeMode) CollegeScheduleStore.save(this,collegeWeekKey(),data.mapValues{it.value.toList()})
  ScheduleStore.save(this,data.mapValues{it.value.toList()})
  LessonStartReminderScheduler.refresh(this)
  LessonEndReminderScheduler.refresh(this)
  ScheduleWidget.updateAll(this)
 }
 private fun showLessonReminderDialog(){
  val prefs=getSharedPreferences("school_lesson_notifications",MODE_PRIVATE)
  val premiumAvailable=PremiumManager.isActive(this)
  val intervals=if(premiumAvailable) listOf(1,2,5,10) else listOf(1,2)
  val labels=if(premiumAvailable) listOf("За 1 минуту","За 2 минуты","За 5 минут","За 10 минут")
   else listOf("За 1 минуту · бесплатно","За 2 минуты · бесплатно")
  val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(8),dp(20),0)}
  val enabled=GlassControls.switch(this, uiAccent()).apply{text="Напоминать о начале уроков";isChecked=prefs.getBoolean("enabled",false);setTextColor(Color.WHITE);textSize=14f}
  panel.addView(enabled,LinearLayout.LayoutParams(-1,dp(52)))
  panel.addView(label("ЗА СКОЛЬКО МИНУТ",10f,0xFFC9BEFF.toInt(),true),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12)})
  val delay=Spinner(this).apply{
   adapter=android.widget.ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,labels)
   setSelection(intervals.indexOf(prefs.getInt("minutes",2)).takeIf{it>=0} ?: 1)
  }
  panel.addView(delay,LinearLayout.LayoutParams(-1,dp(48)).apply{topMargin=dp(4)})
  val endEnabled=GlassControls.switch(this, uiAccent()).apply{
   text=if(premiumAvailable) "Напоминать об окончании уроков" else "✦ Напоминать об окончании уроков · Premium"
   isChecked=premiumAvailable && prefs.getBoolean("end_enabled",false)
   isEnabled=premiumAvailable
   setTextColor(if(premiumAvailable) Color.WHITE else 0xFF8993AA.toInt())
  }
  panel.addView(endEnabled,LinearLayout.LayoutParams(-1,dp(52)).apply{topMargin=dp(12)})
  panel.addView(label(if(premiumAvailable) "Доступны интервалы 1, 2, 5 и 10 минут. Напоминание об окончании входит в School Premium." else "Бесплатно доступны только 1–2 минуты. Интервалы 5–10 минут и напоминание об окончании урока доступны в School Premium.",10f,0xFF9FA9BC.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(2)})
  if(!premiumAvailable) {
   val premiumInfo=glassButton("Открыть School Premium",true)
   premiumInfo.setOnClickListener{startActivity(Intent(this,PremiumActivity::class.java))}
   panel.addView(premiumInfo,LinearLayout.LayoutParams(-1,dp(42)).apply{topMargin=dp(10)})
  }
  val dialog=AlertDialog.Builder(this).setTitle("Напоминания об уроках").setView(panel)
   .setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create()
  dialog.setOnShowListener {
   keepDialogButtonsInline(dialog)
   dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
    val startMinutes=intervals[delay.selectedItemPosition.coerceIn(intervals.indices)]
    val save={
     prefs.edit().putBoolean("enabled",enabled.isChecked).putInt("minutes",startMinutes)
      .putBoolean("end_enabled",premiumAvailable && endEnabled.isChecked)
      .putInt("end_minutes",prefs.getInt("end_minutes",2).takeIf{it in setOf(1,2,5,10)} ?: 2).apply()
     LessonStartReminderScheduler.refresh(this)
     LessonEndReminderScheduler.refresh(this)
     Toast.makeText(this,"Настройки напоминаний сохранены",Toast.LENGTH_SHORT).show()
     dialog.dismiss()
    }
    if((enabled.isChecked && startMinutes>2) || endEnabled.isChecked) {
     PremiumGate.requirePremium(this,PremiumFeature.SMART_NOTIFICATIONS,save)
    } else save()
   }
  }
  dialog.show()
 }
 private fun collegeWeekKey(offset:Int=collegeWeekOffset):String {
  val c=Calendar.getInstance()
  val back=(c.get(Calendar.DAY_OF_WEEK)+5)%7
  c.add(Calendar.DAY_OF_MONTH,-back+offset*7)
  return SimpleDateFormat("yyyy-MM-dd",Locale.US).format(c.time)
 }
 private fun buildCollegeWeekControls():android.view.View {
  val card=glassCard(18f).apply{setPadding(dp(10),dp(10),dp(10),dp(10))}
  val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
  val date=Calendar.getInstance().apply{add(Calendar.DAY_OF_MONTH,-((get(Calendar.DAY_OF_WEEK)+5)%7)+collegeWeekOffset*7)}
  val caption=label("Неделя с "+SimpleDateFormat("d MMM",Locale("ru")).format(date.time),12f,Color.WHITE,true).apply{gravity=Gravity.CENTER}
  row.addView(glassButton("‹").apply{setOnClickListener{changeCollegeWeek(-1)}},LinearLayout.LayoutParams(dp(44),dp(42)))
  row.addView(caption,LinearLayout.LayoutParams(0,dp(42),1f))
  row.addView(glassButton("›").apply{setOnClickListener{changeCollegeWeek(1)}},LinearLayout.LayoutParams(dp(44),dp(42)))
  card.addView(row)
  card.addView(glassButton("Скопировать прошлую неделю").apply{setOnClickListener{copyPreviousCollegeWeek()}},LinearLayout.LayoutParams(-1,dp(42)).apply{topMargin=dp(7)})
  card.addView(glassButton("Настроить звонки: будни и суббота").apply{setOnClickListener{editCollegeBells()}},LinearLayout.LayoutParams(-1,dp(42)).apply{topMargin=dp(7)})
  return card
 }
 private fun changeCollegeWeek(delta:Int) {
  persist()
  collegeWeekOffset=(collegeWeekOffset+delta).coerceIn(-52,52)
  data=CollegeScheduleStore.load(this,collegeWeekKey())
  ScheduleStore.save(this,data.mapValues{it.value.toList()})
  showTab(0)
 }
 private fun copyPreviousCollegeWeek() {
  val previous=CollegeScheduleStore.load(this,collegeWeekKey(-1))
  if(previous.values.all{it.isEmpty()}) { Toast.makeText(this,"В предыдущей неделе пока нет занятий",Toast.LENGTH_SHORT).show(); return }
  AlertDialog.Builder(this).setTitle("Скопировать прошлую неделю?")
   .setMessage("Текущая неделя будет заменена копией прошлой. После копирования занятия можно редактировать.")
   .setNegativeButton("Отмена",null).setPositiveButton("Скопировать"){_,_->
    data=previous.mapValues{it.value.map{lesson->lesson.copy()}.toMutableList()}.toMutableMap()
    persist();showTab(0)
   }.show()
 }
 private fun schoolBellPrefs()=getSharedPreferences("school_bell_settings",MODE_PRIVATE)
 private fun schoolBellTime(index:Int):Pair<String,String> {
  val prefs=schoolBellPrefs()
  val startText=prefs.getString("first_start","08:30") ?: "08:30"
  val parts=startText.split(":")
  val first=(parts.getOrNull(0)?.toIntOrNull() ?: 8)*60+(parts.getOrNull(1)?.toIntOrNull() ?: 30)
  val duration=prefs.getInt("lesson_duration",45).coerceIn(20,120)
  val pause=prefs.getInt("break_duration",10).coerceIn(0,60)
  val from=first+index*(duration+pause);val to=from+duration
  fun fmt(v:Int)="%02d:%02d".format(Locale.US,(v/60)%24,v%60)
  return fmt(from) to fmt(to)
 }
 private fun showSchoolBellSettings(){
  val prefs=schoolBellPrefs()
  val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(8),dp(18),dp(4))}
  fun field(title:String,value:String,hint:String):EditText {
   panel.addView(label(title,11f,0xFFC9BEFF.toInt(),true))
   return EditText(this).apply {
    setText(value);this.hint=hint;setSingleLine();setTextColor(Color.WHITE);setHintTextColor(0xFF8993AA.toInt())
    background=glassBackground(0x33FFFFFF,13f);setPadding(dp(12),dp(8),dp(12),dp(8))
    panel.addView(this,LinearLayout.LayoutParams(-1,dp(48)).apply{topMargin=dp(4);bottomMargin=dp(10)})
   }
  }
  panel.addView(label("Задай звонки один раз — время уроков будет рассчитываться автоматически.",12f,0xFFB8C0D4.toInt()))
  val first=field("НАЧАЛО ПЕРВОГО УРОКА",prefs.getString("first_start","08:30") ?: "08:30","08:30")
  val duration=field("ДЛИТЕЛЬНОСТЬ УРОКА, МИНУТ",prefs.getInt("lesson_duration",45).toString(),"45")
  val pause=field("ДЛИТЕЛЬНОСТЬ ПЕРЕМЕНЫ, МИНУТ",prefs.getInt("break_duration",10).toString(),"10")
  AlertDialog.Builder(this).setTitle("Звонки школы").setView(ScrollView(this).apply{addView(panel)})
   .setNegativeButton("Отмена",null).setPositiveButton("Сохранить"){_,_->
    val start=first.text.toString().trim();val d=duration.text.toString().toIntOrNull();val p=pause.text.toString().toIntOrNull()
    if(!valid(start)||d==null||d !in 20..120||p==null||p !in 0..60){Toast.makeText(this,"Проверь время и длительность уроков/перемен",Toast.LENGTH_LONG).show();return@setPositiveButton}
    prefs.edit().putString("first_start",start).putInt("lesson_duration",d).putInt("break_duration",p).putBoolean("configured",true).apply()
    Toast.makeText(this,"Звонки сохранены. Новые уроки можно добавлять без времени.",Toast.LENGTH_LONG).show()
   }.show()
 }
 private fun showBellTemplatesDialog(){
  val templates=listOf(
   "Стандартный · 45 мин урок / 10 мин перемена · с 08:30" to Pair(8*60+30,Pair(45,10)),
   "Сокращённый · 40 мин / 10 мин · с 08:30" to Pair(8*60+30,Pair(40,10)),
   "Плотный · 45 мин / 5 мин · с 08:30" to Pair(8*60+30,Pair(45,5)),
   "Субботний · 40 мин / 5 мин · с 09:00" to Pair(9*60,Pair(40,5))
  )
  AlertDialog.Builder(this).setTitle("Шаблоны звонков")
   .setMessage("Шаблон заменит время всех занятий на выбранном дне: ${days[selectedDay-1]}. Предметы и кабинеты сохранятся.")
   .setItems(templates.map{it.first}.toTypedArray()){_,which->
    val lessons=data[selectedDay].orEmpty()
    if(lessons.isEmpty()){
     Toast.makeText(this,"Сначала добавь занятия на выбранный день",Toast.LENGTH_SHORT).show()
     return@setItems
    }
    val template=templates[which].second
    val duration=template.second.first;val pause=template.second.second
    var cursor=template.first
    data[selectedDay]=lessons.map{lesson->
     val from=cursor;val to=cursor+duration;cursor=to+pause
     lesson.copy(start="%02d:%02d".format(Locale.US,from/60,from%60),end="%02d:%02d".format(Locale.US,to/60,to%60))
    }.toMutableList()
    persist();render()
    Toast.makeText(this,"Шаблон применён к ${days[selectedDay-1]}",Toast.LENGTH_LONG).show()
   }.setNegativeButton("Отмена",null).show()
 }
 private fun editCollegeBells() {
  val prefs=getSharedPreferences("school_college_bells",MODE_PRIVATE)
  val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(8),dp(18),0)}
  fun input(title:String,key:String,hint:String):EditText {
   panel.addView(label(title,11f,0xFFC9BEFF.toInt(),true))
   val e=EditText(this).apply{setText(prefs.getString(key,"") ?: "");this.hint=hint;setTextColor(Color.WHITE);setHintTextColor(0xFF8993AA.toInt());minLines=3;maxLines=8;gravity=Gravity.TOP;background=glassBackground(0x33FFFFFF,13f);setPadding(dp(12),dp(9),dp(12),dp(9))}
   panel.addView(e,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(5);bottomMargin=dp(12)})
   return e
  }
  val weekdays=input("ПОНЕДЕЛЬНИК — ПЯТНИЦА","weekday_bells","1 пара: 08:30–10:00")
  val saturday=input("СУББОТА","saturday_bells","1 пара: 09:00–10:30")
  AlertDialog.Builder(this).setTitle("Расписание звонков").setView(ScrollView(this).apply{addView(panel)})
   .setNegativeButton("Отмена",null).setPositiveButton("Сохранить"){_,_->prefs.edit().putString("weekday_bells",weekdays.text.toString().trim()).putString("saturday_bells",saturday.text.toString().trim()).apply();Toast.makeText(this,"Звонки сохранены отдельно для будней и субботы",Toast.LENGTH_SHORT).show()}.show()
 }
 private fun showStudyModeDialog() {
  val group=RadioGroup(this).apply{orientation=RadioGroup.VERTICAL}
  group.addView(GlassControls.radioButton(this, uiAccent()).apply{text="Школа";id=1;isChecked=!collegeMode})
  group.addView(GlassControls.radioButton(this, uiAccent()).apply{text="Колледж";id=2;isChecked=collegeMode})
  AlertDialog.Builder(this).setTitle("Режим обучения").setMessage("Школьное расписание и расписание колледжа хранятся отдельно.")
   .setView(group).setNegativeButton("Отмена",null).setPositiveButton("Применить"){_,_->
    val newMode=group.checkedRadioButtonId==2
    if(newMode!=collegeMode) {
     if(!collegeMode) getSharedPreferences("school_study_mode",MODE_PRIVATE).edit().putString("school_schedule_backup",getSharedPreferences("school_widget_prefs",MODE_PRIVATE).getString("schedule_json","{}")).apply()
     else getSharedPreferences("school_study_mode",MODE_PRIVATE).getString("school_schedule_backup",null)?.let{getSharedPreferences("school_widget_prefs",MODE_PRIVATE).edit().putString("schedule_json",it).commit()}
     collegeMode=newMode
     getSharedPreferences("school_study_mode",MODE_PRIVATE).edit().putBoolean("college_mode",collegeMode).apply()
     data=if(collegeMode) CollegeScheduleStore.load(this,collegeWeekKey()) else ScheduleStore.load(this)
     ScheduleStore.save(this,data.mapValues{it.value.toList()})
     showTab(0)
    }
   }.show()
 }
}
