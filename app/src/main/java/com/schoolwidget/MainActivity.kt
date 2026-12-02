package com.schoolwidget
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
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
 override fun onCreate(savedInstanceState:Bundle?) { super.onCreate(savedInstanceState); data=ScheduleStore.load(this); window.statusBarColor=Color.rgb(11,11,16); window.navigationBarColor=Color.rgb(11,11,16); buildUi(); render(); UpdateChecker.check(this,false); requestClockPermissionIfNeeded() }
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
 private fun label(s:String,size:Float,color:Int,bold:Boolean=false)=TextView(this).apply { text=s;textSize=size;setTextColor(color);if(bold)setTypeface(null,android.graphics.Typeface.BOLD) }
 private fun glassBackground(fill:Int=0x26FFFFFF,radius:Float=20f):android.graphics.drawable.GradientDrawable {
  return android.graphics.drawable.GradientDrawable().apply {
   setColor(fill)
   cornerRadius=dp(radius.toInt()).toFloat()
   setStroke(dp(1),0x44FFFFFF)
  }
 }
 private fun glassButton(textValue:String,accent:Boolean=false)=Button(this).apply {
  text=textValue
  textSize=14f
  isAllCaps=false
  setTextColor(Color.WHITE)
  background=glassBackground(if(accent) 0xAA6554C8.toInt() else 0x332D344A,16f)
  stateListAnimator=null
  elevation=dp(2).toFloat()
 }
 private fun buildUi() {
  val root=LinearLayout(this).apply {
   orientation=LinearLayout.VERTICAL
   setPadding(dp(18),dp(18),dp(18),dp(14))
   background=android.graphics.drawable.GradientDrawable(
    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
    intArrayOf(0xFF101525.toInt(),0xFF17172A.toInt(),0xFF111827.toInt())
   )
  }
  val header=LinearLayout(this).apply {
   orientation=LinearLayout.VERTICAL
   setPadding(dp(18),dp(18),dp(18),dp(18))
   background=glassBackground(0x332C3150,22f)
  }
  header.addView(label("SCHOOL WIDGET",11f,0xFFB8A9FF.toInt(),true))
  header.addView(label("Твоё расписание",27f,Color.WHITE,true),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(5)})
  header.addView(label("Уроки, занятия и планы на неделю",13f,0xFFC1C5D4.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(4)})
  root.addView(header,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})

  val settings=glassButton("⚙  Настроить виджет",true).apply{setOnClickListener{showWidgetSettings()}}
  root.addView(settings,LinearLayout.LayoutParams(-1,dp(48)).apply{bottomMargin=dp(8)})

  val backupRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  val export=glassButton("↓  Экспорт").apply{setOnClickListener{exportBackup()}}
  val import=glassButton("↑  Импорт").apply{setOnClickListener{importBackup()}}
  backupRow.addView(export,LinearLayout.LayoutParams(0,dp(44),1f).apply{marginEnd=dp(5)})
  backupRow.addView(import,LinearLayout.LayoutParams(0,dp(44),1f).apply{marginStart=dp(5)})
  root.addView(backupRow,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(8)})

  val updateButton=glassButton("↻  Проверить обновления").apply{setOnClickListener{UpdateChecker.check(this@MainActivity,true)}}
  root.addView(updateButton,LinearLayout.LayoutParams(-1,dp(44)).apply{bottomMargin=dp(12)})

  dayBar=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;setPadding(0,dp(4),0,dp(10))}
  root.addView(dayBar)
  info=label("",13f,0xFFB8A9FF.toInt(),true).apply{setPadding(dp(4),dp(4),dp(4),dp(8))}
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
    background=glassBackground(if(selected)0xAA6554C8.toInt() else 0x22FFFFFF,13f)
    setPadding(dp(5),dp(11),dp(5),dp(11))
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
    setPadding(dp(14),dp(14),dp(10),dp(14))
    background=glassBackground(0x25FFFFFF,17f)
   }
   val accent=android.view.View(this).apply{background=glassBackground(if(idx==0)0xFF9B83FF.toInt() else 0xFF65708D.toInt(),4f)}
   row.addView(accent,LinearLayout.LayoutParams(dp(4),dp(38)).apply{marginEnd=dp(12)})
   row.addView(label("${l.start}–${l.end}\n${l.subject}",15f,Color.WHITE,idx==0),LinearLayout.LayoutParams(0,-2,1f))
   val del=label("✕",18f,0xFFFF929D.toInt(),true).apply{
    setPadding(dp(12),dp(8),dp(8),dp(8))
    setOnClickListener{data[selectedDay]?.removeAt(idx);persist();render()}
   }
   row.addView(del)
   list.addView(row,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(7)})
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


 private fun exportBackup() {
  val intent=Intent(Intent.ACTION_CREATE_DOCUMENT).apply{
   addCategory(Intent.CATEGORY_OPENABLE)
   type="application/json"
   putExtra(Intent.EXTRA_TITLE,"schoolwidget-backup.json")
  }
  startActivityForResult(intent,4101)
 }
 private fun importBackup() {
  val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
   addCategory(Intent.CATEGORY_OPENABLE)
   type="application/json"
  }
  startActivityForResult(intent,4102)
 }
 override fun onActivityResult(requestCode:Int,resultCode:Int,result:Intent?) {
  super.onActivityResult(requestCode,resultCode,result)
  if(resultCode!=RESULT_OK) return
  val uri=result?.data ?: return
  try {
   if(requestCode==4101) {
    val root=JSONObject()
    root.put("format","school-widget-backup")
    root.put("version",1)
    root.put("exportedAt",System.currentTimeMillis())
    val schedule=JSONObject()
    for(day in 1..7) {
     val arr=JSONArray()
     (data[day] ?: emptyList()).forEach { lesson ->
      arr.put(JSONObject().put("subject",lesson.subject).put("start",lesson.start).put("end",lesson.end))
     }
     schedule.put(day.toString(),arr)
    }
    root.put("schedule",schedule)
    val prefs=getSharedPreferences("school_widget_prefs",MODE_PRIVATE)
    root.put("widgetSettings",JSONObject()
     .put("theme",prefs.getString("widget_theme","amber"))
     .put("glass",prefs.getBoolean("widget_glass",true))
     .put("textSize",prefs.getInt("widget_text_size",1)))
    contentResolver.openOutputStream(uri)?.use { it.write(root.toString(2).toByteArray(Charsets.UTF_8)) }
     ?: throw IllegalStateException("Не удалось открыть файл для записи")
    Toast.makeText(this,"Резервная копия сохранена",Toast.LENGTH_LONG).show()
   } else if(requestCode==4102) {
    val raw=contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use{it.readText()}
     ?: throw IllegalStateException("Не удалось прочитать файл")
    val root=JSONObject(raw)
    if(root.optString("format")!="school-widget-backup") throw IllegalArgumentException("Это не файл резервной копии School Widget")
    val schedule=root.optJSONObject("schedule") ?: throw IllegalArgumentException("В файле нет расписания")
    val restored=mutableMapOf<Int,MutableList<Lesson>>()
    for(day in 1..7) {
     val arr=schedule.optJSONArray(day.toString()) ?: JSONArray()
     if(arr.length()>40) throw IllegalArgumentException("Слишком много уроков в одном дне")
     val lessons=mutableListOf<Lesson>()
     for(i in 0 until arr.length()) {
      val item=arr.optJSONObject(i) ?: throw IllegalArgumentException("Повреждена запись урока")
      val subject=item.optString("subject").trim()
      val start=item.optString("start")
      val end=item.optString("end")
      if(subject.isEmpty() || !valid(start) || !valid(end) || start>=end)
       throw IllegalArgumentException("Проверь название и время урока в файле")
      lessons.add(Lesson(subject,start,end))
     }
     restored[day]=lessons.sortedBy{it.start}.toMutableList()
    }
    data=restored
    persist()
    root.optJSONObject("widgetSettings")?.let { settings ->
     val themes=setOf("amber","blue","purple","emerald","graphite","custom")
     val theme=settings.optString("theme","amber").let{if(it in themes) it else "amber"}
     val textSize=settings.optInt("textSize",1).coerceIn(0,2)
     getSharedPreferences("school_widget_prefs",MODE_PRIVATE).edit()
      .putString("widget_theme",theme)
      .putString("widget_custom_color",settings.optString("customColor",""))
      .putInt("widget_custom_color_value",settings.optInt("customColorValue",0))
      .putBoolean("widget_glass",settings.optBoolean("glass",true))
      .putInt("widget_text_size",textSize).apply()
     ScheduleWidget.updateAll(this)
    }
    render()
    Toast.makeText(this,"Расписание и настройки восстановлены",Toast.LENGTH_LONG).show()
   }
  } catch(e:Exception) {
   Toast.makeText(this,"Не удалось обработать файл: ${e.message ?: "ошибка формата"}",Toast.LENGTH_LONG).show()
  }
 }

 private fun valid(v:String)=Regex("^([01]?[0-9]|2[0-3]):[0-5][0-9]$").matches(v)
 private fun persist(){ScheduleStore.save(this,data.mapValues{it.value.toList()})}
}
