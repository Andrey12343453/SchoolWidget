package com.schoolwidget
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.os.Bundle
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.widget.*
class MainActivity:Activity() {
 private val days=listOf("Пн","Вт","Ср","Чт","Пт","Сб","Вс")
 private var selectedDay=1
 private lateinit var list:LinearLayout
 private lateinit var dayBar:LinearLayout
 private lateinit var info:TextView
 private var data=mutableMapOf<Int,MutableList<Lesson>>()
 private var appAccent=0xFF9B83FF.toInt()
 private var appGlassOpacity=42
 private var appBackground=0
 private var appCompact=false
 private var appCornerStyle=1
 private var updateChannel="shared"
 private var schedulePhotoUri:Uri?=null
 private val PHOTO_REQUEST=7314
 override fun onCreate(savedInstanceState:Bundle?) { super.onCreate(savedInstanceState); data=ScheduleStore.load(this); loadAppAppearance(); updateChannel=getSharedPreferences("school_update_settings",MODE_PRIVATE).getString("channel","shared") ?: "shared"; window.statusBarColor=0xFF101525.toInt(); window.navigationBarColor=0xFF101525.toInt(); buildUi(); render(); UpdateChecker.check(this,false); requestClockPermissionIfNeeded() }
 override fun onResume() { super.onResume(); WidgetClock.schedule(this) }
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
 private fun loadAppAppearance() {
  val p=getSharedPreferences("school_app_appearance",MODE_PRIVATE)
  appAccent=p.getInt("accent",0xFF9B83FF.toInt())
  appGlassOpacity=p.getInt("glass",42).coerceIn(15,85)
  appBackground=p.getInt("background",0).coerceIn(0,2)
  appCompact=p.getBoolean("compact",false)
  appCornerStyle=p.getInt("corners",1).coerceIn(0,2)
 }
 private fun appBackgroundColors()=when(appBackground) {
  1 -> intArrayOf(0xFF081B27.toInt(),0xFF102C3A.toInt(),0xFF101C2B.toInt())
  2 -> intArrayOf(0xFF1A102B.toInt(),0xFF241638.toInt(),0xFF101525.toInt())
  else -> intArrayOf(0xFF101525.toInt(),0xFF17172A.toInt(),0xFF111827.toInt())
 }
 private fun label(s:String,size:Float,color:Int,bold:Boolean=false)=TextView(this).apply { text=s;textSize=size;setTextColor(color);if(bold)setTypeface(null,android.graphics.Typeface.BOLD) }
 private fun glassBackground(fill:Int=0x26FFFFFF,radius:Float=20f):android.graphics.drawable.GradientDrawable {
  val baseAlpha=Color.alpha(fill)
  val alpha=(baseAlpha*appGlassOpacity/42f).toInt().coerceIn(8,190)
  val c=Color.argb(alpha,Color.red(fill),Color.green(fill),Color.blue(fill))
  return android.graphics.drawable.GradientDrawable(
   android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
   intArrayOf(c,Color.argb((alpha*0.58f).toInt(),Color.red(fill),Color.green(fill),Color.blue(fill)))
  ).apply { cornerRadius=dp(radius.toInt()).toFloat(); setStroke(dp(1),0x66FFFFFF) }
 }
 private fun glassButton(textValue:String,accent:Boolean=false)=Button(this).apply {
  text=textValue;textSize=14f;isAllCaps=false;setTextColor(Color.WHITE)
  background=glassBackground(if(accent) appAccent else 0x332D344A,16f)
  stateListAnimator=null;elevation=dp(3).toFloat()
 }
 private fun buildUi() {
  val root=LinearLayout(this).apply {
   orientation=LinearLayout.VERTICAL
   setPadding(dp(18),dp(18),dp(18),dp(14))
   background=android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,appBackgroundColors())
  }
  val header=LinearLayout(this).apply {
   orientation=LinearLayout.VERTICAL
   setPadding(dp(18),dp(18),dp(18),dp(18))
   background=glassBackground(0x552C3150,24f)
  }
  header.addView(label("SCHOOL WIDGET",11f,0xFFB8A9FF.toInt(),true))
  header.addView(label("Твоё расписание",27f,Color.WHITE,true),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(5)})
  header.addView(label("Уроки, занятия и планы на неделю",13f,0xFFC1C5D4.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(4)})
  root.addView(header,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})

  val settings=glassButton("⚙  Настроить виджет",true).apply{setOnClickListener{showWidgetSettings()}}
  root.addView(settings,LinearLayout.LayoutParams(-1,dp(48)).apply{bottomMargin=dp(8)})

  val appearance=glassButton("◈  Внешний вид приложения").apply{setOnClickListener{showAppAppearance()}}
  root.addView(appearance,LinearLayout.LayoutParams(-1,dp(44)).apply{bottomMargin=dp(8)})

  val updateButton=glassButton("↻  Проверить обновления").apply{setOnClickListener{UpdateChecker.check(this@MainActivity,true)}}
  root.addView(updateButton,LinearLayout.LayoutParams(-1,dp(44)).apply{bottomMargin=dp(8)})

  val channelButton=glassButton("⇄  Канал обновлений: "+if(updateChannel=="personal")"Личный" else "Общий").apply{setOnClickListener{showUpdateChannelSettings()}}
  root.addView(channelButton,LinearLayout.LayoutParams(-1,dp(44)).apply{bottomMargin=dp(8)})
  val photoButton=glassButton("▧  Фото расписания").apply{setOnClickListener{showSchedulePhotoMenu()}}
  root.addView(photoButton,LinearLayout.LayoutParams(-1,dp(44)).apply{bottomMargin=dp(12)})

  dayBar=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;setPadding(0,dp(4),0,dp(10))}
  root.addView(dayBar)
  info=label("",13f,appAccent,true).apply{setPadding(dp(4),dp(4),dp(4),dp(8))}
  root.addView(info)
  val add=glassButton("+  Добавить занятие",true).apply{setOnClickListener{addLesson()}}
  root.addView(add,LinearLayout.LayoutParams(-1,dp(48)).apply{bottomMargin=dp(10)})

  val scroll=ScrollView(this).apply{clipToPadding=false}
  list=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(0,dp(2),0,dp(8))}
  scroll.addView(list)
  root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
  val hint=label("Добавь School Widget на главный экран: удерживай пустое место → Виджеты → School Widget.",12f,0xFF9EA6BC.toInt()).apply{setPadding(dp(4),dp(10),dp(4),0)}
  root.addView(hint)
  setContentView(root)
 }
 private fun render() {
  dayBar.removeAllViews()
  days.forEachIndexed{idx,name->
   val d=idx+1
   val selected=d==selectedDay
   val b=label(name,13f,if(selected)Color.WHITE else 0xFFB5B9C9.toInt(),selected).apply{
    gravity=Gravity.CENTER
    background=glassBackground(if(selected)appAccent else 0x22FFFFFF,13f)
    setPadding(dp(5),dp(if(appCompact)8 else 11),dp(5),dp(if(appCompact)8 else 11))
    setOnClickListener{selectedDay=d;render()}
   }
   dayBar.addView(b,LinearLayout.LayoutParams(0,dp(42),1f).apply{marginEnd=dp(4)})
  }
  list.removeAllViews()
  val lessons=data[selectedDay]?:mutableListOf()
  info.text=if(lessons.isEmpty())"ПОКА НЕТ ЗАНЯТИЙ НА ЭТОТ ДЕНЬ" else "ЗАНЯТИЯ · ${lessons.size}"
  if(lessons.isEmpty()){
   val empty=LinearLayout(this).apply{
    orientation=LinearLayout.VERTICAL
    gravity=Gravity.CENTER
    setPadding(dp(18),dp(28),dp(18),dp(28))
    background=glassBackground(0x22FFFFFF,20f)
   }
   empty.addView(label("✦",28f,0xFFB8A9FF.toInt(),true).apply{gravity=Gravity.CENTER})
   empty.addView(label("Свободный день",17f,Color.WHITE,true).apply{gravity=Gravity.CENTER})
   empty.addView(label("Можно немного передохнуть",13f,0xFFB5B9C9.toInt()).apply{gravity=Gravity.CENTER})
   list.addView(empty,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(4)})
  }
  lessons.forEachIndexed{idx,l->
   val row=LinearLayout(this).apply{
    orientation=LinearLayout.HORIZONTAL
    gravity=Gravity.CENTER_VERTICAL
    setPadding(dp(14),dp(if(appCompact)10 else 14),dp(10),dp(if(appCompact)10 else 14))
    background=glassBackground(0x35FFFFFF,19f)
   }
   val accent=android.view.View(this).apply{background=glassBackground(if(idx==0)appAccent else 0xFF65708D.toInt(),4f)}
   row.addView(accent,LinearLayout.LayoutParams(dp(4),dp(38)).apply{marginEnd=dp(12)})
   row.addView(label("${l.start}–${l.end}\n${l.subject}",15f,Color.WHITE,idx==0),LinearLayout.LayoutParams(0,-2,1f))
   val del=label("✕",18f,0xFFFF929D.toInt(),true).apply{
    setPadding(dp(12),dp(8),dp(8),dp(8))
    setOnClickListener{data[selectedDay]?.removeAt(idx);persist();render()}
   }
   row.addView(del)
   list.addView(row,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(7)})
  }

  val summaryDefault=if(lessons.isEmpty()) "Отдыхаем" else lessons.joinToString("   •   "){"${it.start} ${it.subject}"}
  val summaryPrefs=getSharedPreferences("school_day_summaries",MODE_PRIVATE)
  val summaryText=summaryPrefs.getString("day_${selectedDay}",null) ?: summaryDefault
  val summaryHeader=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
  val summaryTitle=label("СТРОКА ДНЯ · ${days[selectedDay-1].uppercase()}",10f,0xFFB8A9FF.toInt(),true)
  summaryTitle.setPadding(dp(4),dp(18),dp(4),dp(7))
  summaryHeader.addView(summaryTitle,LinearLayout.LayoutParams(0,-2,1f))
  val editSummary=label("Изменить",11f,Color.WHITE,true).apply{
   setPadding(dp(10),dp(7),dp(10),dp(7))
   background=glassBackground(0x332D344A,12f)
   setOnClickListener{editDaySummary(selectedDay,summaryDefault)}
  }
  summaryHeader.addView(editSummary)
  list.addView(summaryHeader)
  val summaryCard=LinearLayout(this).apply{
   orientation=LinearLayout.HORIZONTAL
   gravity=Gravity.CENTER_VERTICAL
   setPadding(dp(14),dp(13),dp(14),dp(13))
   background=glassBackground(0x33FFFFFF,16f)
   setOnClickListener{editDaySummary(selectedDay,summaryDefault)}
  }
  val summaryScroll=HorizontalScrollView(this).apply{
   isHorizontalScrollBarEnabled=false
   addView(label(summaryText,13f,Color.WHITE,true))
  }
  summaryCard.addView(summaryScroll,LinearLayout.LayoutParams(-1,-2))
  list.addView(summaryCard,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(2);bottomMargin=dp(12)})
 }

 private fun editDaySummary(day:Int,defaultText:String) {
  val prefs=getSharedPreferences("school_day_summaries",MODE_PRIVATE)
  val input=EditText(this).apply{
   setText(prefs.getString("day_${day}",defaultText))
   hint="Например: Математика • Русский • История"
   setTextColor(Color.WHITE)
   setHintTextColor(0xFF88889A.toInt())
   minLines=2
   maxLines=4
  }
  val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(8),dp(18),0);addView(input)}
  AlertDialog.Builder(this).setTitle("Строка дня · ${days[day-1]}")
   .setMessage("Эта подпись сохраняется отдельно для каждого дня. Оставь поле пустым, чтобы вернуть автоматический список уроков.")
   .setView(panel).setNegativeButton("Отмена",null)
   .setNeutralButton("Авто"){_,_->prefs.edit().remove("day_${day}").apply();render()}
   .setPositiveButton("Сохранить"){_,_->
    val value=input.text.toString().trim()
    if(value.isEmpty()) prefs.edit().remove("day_${day}").apply()
    else prefs.edit().putString("day_${day}",value).apply()
    render()
   }.show()
 }
 private fun showSchedulePhotoMenu() {
  val saved=getSharedPreferences("school_schedule_photo",MODE_PRIVATE).getString("uri",null)
  val choices=if(saved.isNullOrBlank()) arrayOf("Загрузить фотографию") else arrayOf("Посмотреть фотографию","Заменить фотографию","Удалить фотографию")
  AlertDialog.Builder(this).setTitle("Фото расписания").setItems(choices){_,which->
   if(saved.isNullOrBlank() || (saved.isNotBlank() && which==1)) chooseSchedulePhoto()
   else if(which==0) showSchedulePhoto(Uri.parse(saved))
   else if(which==2) {
    getSharedPreferences("school_schedule_photo",MODE_PRIVATE).edit().remove("uri").apply()
    schedulePhotoUri=null
    Toast.makeText(this,"Фотография удалена",Toast.LENGTH_SHORT).show()
   }
  }.setNegativeButton("Закрыть",null).show()
 }
 private fun chooseSchedulePhoto() {
  val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
   addCategory(Intent.CATEGORY_OPENABLE)
   type="image/*"
   addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
  }
  startActivityForResult(intent,PHOTO_REQUEST)
 }
 @Deprecated("Deprecated in Android")
 override fun onActivityResult(requestCode:Int,resultCode:Int,dataIntent:Intent?) {
  super.onActivityResult(requestCode,resultCode,dataIntent)
  if(requestCode==PHOTO_REQUEST && resultCode==RESULT_OK) {
   val uri=dataIntent?.data ?: return
   try { contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch(_:Exception) {}
   getSharedPreferences("school_schedule_photo",MODE_PRIVATE).edit().putString("uri",uri.toString()).apply()
   schedulePhotoUri=uri
   showSchedulePhoto(uri)
   Toast.makeText(this,"Фотография расписания сохранена",Toast.LENGTH_SHORT).show()
  }
 }
 private fun showSchedulePhoto(uri:Uri) {
  try {
   val image=ImageView(this).apply{
    setImageURI(uri)
    adjustViewBounds=true
    scaleType=android.widget.ImageView.ScaleType.FIT_CENTER
    maxHeight=dp(620)
   }
   val scroll=ScrollView(this).apply{
    setPadding(dp(8),dp(8),dp(8),dp(8))
    addView(image,LinearLayout.LayoutParams(-1,-2))
   }
   AlertDialog.Builder(this).setTitle("Моё расписание").setView(scroll)
    .setPositiveButton("Закрыть",null).setNeutralButton("Заменить"){_,_->chooseSchedulePhoto()}.show()
  } catch(_:Exception) {
   Toast.makeText(this,"Не удалось открыть фото. Загрузи его ещё раз.",Toast.LENGTH_LONG).show()
  }
 }
 private fun addLesson() {
  val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(8),dp(18),0)}
  val subject=EditText(this).apply{hint="Название урока";setSingleLine()}
  val start=EditText(this).apply{hint="Начало, например 08:30";setSingleLine();setText("08:30")}
  val end=EditText(this).apply{hint="Конец, например 09:15";setSingleLine();setText("09:15")}
  panel.addView(subject);panel.addView(start);panel.addView(end)
  AlertDialog.Builder(this).setTitle("Новый урок").setView(panel).setNegativeButton("Отмена",null).setPositiveButton("Сохранить"){_,_->val n=subject.text.toString().trim();val s=start.text.toString().trim();val e=end.text.toString().trim();if(n.isNotEmpty()&&valid(s)&&valid(e)&&s<e){data.getOrPut(selectedDay){mutableListOf()}.add(Lesson(n,s,e));data[selectedDay]=data[selectedDay]!!.sortedBy{it.start}.toMutableList();persist();render()}else Toast.makeText(this,"Проверь название и время ЧЧ:ММ",Toast.LENGTH_LONG).show()}.show()
 }
 private fun showUpdateChannelSettings() {
  val options=arrayOf("Личный — обновления только на этом телефоне","Общий — обновления для тебя и друга")
  val selected=if(updateChannel=="personal")0 else 1
  AlertDialog.Builder(this)
   .setTitle("Канал стабильных обновлений")
   .setSingleChoiceItems(options,selected){dialog,which->
    updateChannel=if(which==0)"personal" else "shared"
    getSharedPreferences("school_update_settings",MODE_PRIVATE).edit().putString("channel",updateChannel).apply()
    dialog.dismiss()
    buildUi()
    render()
    Toast.makeText(this,if(updateChannel=="personal")"Выбран личный канал" else "Выбран общий канал",Toast.LENGTH_SHORT).show()
   }
   .setNegativeButton("Отмена",null)
   .show()
 }

 private fun showWidgetSettings() {
  val prefs=getSharedPreferences("school_widget_prefs", MODE_PRIVATE)
  val names=arrayOf("Золотой","Синий","Фиолетовый","Изумрудный","Графитовый")
  val keys=arrayOf("amber","blue","purple","emerald","graphite")
  val colors=intArrayOf(0xFFD49A35.toInt(),0xFF3986D8.toInt(),0xFF8055D9.toInt(),0xFF269B78.toInt(),0xFF555565.toInt())
  var selectedTheme=prefs.getString("widget_theme","amber") ?: "amber"
  var selectedColor=prefs.getInt("widget_custom_color_value",Color.rgb(124,77,255))
  var customChosen=selectedTheme=="custom"
  if(!customChosen) selectedColor=colors[keys.indexOf(selectedTheme).coerceAtLeast(0)]
  var glassEnabled=prefs.getBoolean("widget_glass",true)
  var selectedTextSize=prefs.getInt("widget_text_size",1).coerceIn(0,2)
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
  val previewHex=label("",11f,0xFFB8B8C8.toInt()).apply{gravity=Gravity.CENTER;setPadding(0,dp(6),0,0)}
  panel.addView(previewHex)
  panel.addView(section("ГОТОВЫЕ ЦВЕТА"))
  val swatches=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER}
  val wheel=ColorWheelView(this,selectedColor)
  val hex=EditText(this).apply{hint="#RRGGBB";setSingleLine();textSize=14f;setTextColor(Color.WHITE);setHintTextColor(0xFF777788.toInt());setPadding(dp(12),0,dp(12),0);inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS;rounded(this,0xFF242430.toInt(),12f)}
  fun refreshPreview() {
   val c=if(customChosen) selectedColor else colors[keys.indexOf(selectedTheme).coerceAtLeast(0)]
   val bg=if(glassEnabled) Color.argb(190,Color.red(c),Color.green(c),Color.blue(c)) else c
   rounded(preview,bg,22f)
   previewHex.text=String.format("Цвет: #%06X",0xFFFFFF and c)
   if(hex.hasFocus().not()) hex.setText(String.format("#%06X",0xFFFFFF and selectedColor))
   preview.alpha=1f
  }
  names.forEachIndexed{index,name->
   val chip=TextView(this).apply{text="●";textSize=20f;gravity=Gravity.CENTER;setTextColor(colors[index]);setPadding(dp(8),dp(6),dp(8),dp(6));contentDescription=name;setOnClickListener{selectedTheme=keys[index];selectedColor=colors[index];customChosen=false;wheel.setSelectedColorFromOutside(selectedColor);refreshPreview();for(i in 0 until swatches.childCount){swatches.getChildAt(i).alpha=if(i==index)1f else 0.55f}}}
   swatches.addView(chip,LinearLayout.LayoutParams(0,dp(46),1f))
   chip.alpha=if(selectedTheme==keys[index]&&!customChosen)1f else 0.55f
  }
  panel.addView(swatches)
  panel.addView(section("СВОЙ ЦВЕТ · ПОВЕРНИ КРУГ"))
  panel.addView(wheel,LinearLayout.LayoutParams(-1,dp(220)))
  wheel.onColorChanged={c->selectedColor=c;selectedTheme="custom";customChosen=true;refreshPreview()}
  val hexRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
  val hexApply=Button(this).apply{text="Применить";textSize=12f;setTextColor(Color.WHITE);setBackgroundColor(0xFF41417A.toInt());setOnClickListener{
   val raw=hex.text.toString().trim().removePrefix("#")
   try { if(!raw.matches(Regex("[0-9A-Fa-f]{6}"))) throw IllegalArgumentException();selectedColor=Color.parseColor("#$raw");selectedTheme="custom";customChosen=true;refreshPreview();wheel.setSelectedColorFromOutside(selectedColor) } catch(_:Exception){Toast.makeText(this@MainActivity,"Введи цвет в формате #RRGGBB",Toast.LENGTH_SHORT).show()}
  }}
  hexRow.addView(hex,LinearLayout.LayoutParams(0,dp(46),1f).apply{marginEnd=dp(8)});hexRow.addView(hexApply,LinearLayout.LayoutParams(-2,dp(46)))
  panel.addView(hexRow);refreshPreview()
  panel.addView(section("ЭФФЕКТ ФОНА"))
  val glassRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(12),dp(8),dp(8),dp(8));rounded(this,0xFF1D1D28.toInt(),14f)}
  val glassText=label("Жидкое стекло\nПолупрозрачный фон",14f,Color.WHITE,true)
  val glass=Switch(this).apply{isChecked=glassEnabled;setOnCheckedChangeListener{_,checked->glassEnabled=checked;refreshPreview()}}
  glassRow.addView(glassText,LinearLayout.LayoutParams(0,-2,1f));glassRow.addView(glass);panel.addView(glassRow)
  panel.addView(section("РАЗМЕР ТЕКСТА"))
  val sizeGroup=RadioGroup(this).apply{orientation=RadioGroup.HORIZONTAL}
  arrayOf("Маленький","Обычный","Крупный").forEachIndexed{index,name->
   sizeGroup.addView(RadioButton(this).apply{text=name;textSize=11f;setTextColor(Color.WHITE);id=3000+index;isChecked=index==selectedTextSize;buttonTintList=android.content.res.ColorStateList.valueOf(0xFF9B83FF.toInt())})
  }
  panel.addView(sizeGroup)
  val scroll=ScrollView(this).apply{isFillViewport=false;addView(panel)}
  val dialog=AlertDialog.Builder(this).setTitle("Настройка виджета").setView(scroll).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create()
  dialog.setOnShowListener{dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
   val editor=prefs.edit()
   editor.putString("widget_theme",if(customChosen) "custom" else selectedTheme)
   if(customChosen) editor.putInt("widget_custom_color_value",selectedColor).putString("widget_custom_color",String.format("#%06X",0xFFFFFF and selectedColor))
   editor.putBoolean("widget_glass",glassEnabled).putInt("widget_text_size",(sizeGroup.checkedRadioButtonId-3000).coerceIn(0,2)).apply()
   ScheduleWidget.updateAll(this);Toast.makeText(this,"Настройки виджета сохранены",Toast.LENGTH_SHORT).show();dialog.dismiss()
  }}
  dialog.show()
 }


 private fun showAppAppearance() {
  val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(8),dp(18),dp(18))}
  fun heading(t:String)=label(t,11f,0xFFB8A9FF.toInt(),true).apply{setPadding(0,dp(14),0,dp(8))}
  val preview=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(15),dp(16),dp(15));background=glassBackground(0x44FFFFFF,20f)}
  val refreshPreview={preview.background=glassBackground(appAccent,20f);preview.alpha=1f;preview.invalidate()}
  preview.addView(label("SCHOOL WIDGET",10f,0xFFC9C0FF.toInt(),true))
  preview.addView(label("Предпросмотр стекла",18f,Color.WHITE,true),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(7)})
  preview.addView(label("Полупрозрачные карточки и мягкие блики",12f,0xFFD4D7E5.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(4)})
  panel.addView(heading("ПРЕДПРОСМОТР"));panel.addView(preview)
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
  panel.addView(heading("ПРОЗРАЧНОСТЬ СТЕКЛА"))
  val glassValue=label("$appGlassOpacity%",13f,Color.WHITE,true)
  val glassSlider=SeekBar(this).apply{max=70;progress=appGlassOpacity-15;setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
   override fun onProgressChanged(seekBar:SeekBar?,progress:Int,fromUser:Boolean){appGlassOpacity=progress+15;glassValue.text="$appGlassOpacity%";refreshPreview()}
   override fun onStartTrackingTouch(seekBar:SeekBar?){}
   override fun onStopTrackingTouch(seekBar:SeekBar?){}
  })}
  panel.addView(glassValue);panel.addView(glassSlider)
  panel.addView(heading("ФОН ПРИЛОЖЕНИЯ"))
  val bgGroup=RadioGroup(this).apply{orientation=RadioGroup.VERTICAL}
  arrayOf("Ночной космос","Холодный океан","Фиолетовый сумрак").forEachIndexed{idx,t->
   bgGroup.addView(RadioButton(this).apply{text=t;setTextColor(Color.WHITE);buttonTintList=android.content.res.ColorStateList.valueOf(appAccent);id=5000+idx;isChecked=appBackground==idx})
  }
  panel.addView(bgGroup)
  panel.addView(heading("СКРУГЛЕНИЕ КАРТОЧЕК"))
  val cornerGroup=RadioGroup(this).apply{orientation=RadioGroup.HORIZONTAL}
  arrayOf("Мягкое","Обычное","Сильное").forEachIndexed{idx,t->cornerGroup.addView(RadioButton(this).apply{text=t;textSize=12f;setTextColor(Color.WHITE);buttonTintList=android.content.res.ColorStateList.valueOf(appAccent);id=6000+idx;isChecked=appCornerStyle==idx})}
  panel.addView(cornerGroup)
  panel.addView(heading("ПЛОТНОСТЬ ИНТЕРФЕЙСА"))
  val compactSwitch=Switch(this).apply{text="Компактные карточки";setTextColor(Color.WHITE);isChecked=appCompact}
  panel.addView(compactSwitch)
  val scroll=ScrollView(this).apply{addView(panel)}
  val dialog=AlertDialog.Builder(this).setTitle("Оформление приложения").setView(scroll).setNegativeButton("Отмена",null).setPositiveButton("Применить",null).create()
  dialog.setOnShowListener{dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
   appBackground=(bgGroup.checkedRadioButtonId-5000).coerceIn(0,2)
   appCompact=compactSwitch.isChecked
   getSharedPreferences("school_app_appearance",MODE_PRIVATE).edit().putInt("accent",appAccent).putInt("glass",appGlassOpacity).putInt("background",appBackground).putBoolean("compact",appCompact).apply()
   buildUi();render();dialog.dismiss()
  }}
  dialog.show()
 }

 private fun valid(v:String)=Regex("^([01]?[0-9]|2[0-3]):[0-5][0-9]$").matches(v)
 private fun persist(){ScheduleStore.save(this,data.mapValues{it.value.toList()})}
}
