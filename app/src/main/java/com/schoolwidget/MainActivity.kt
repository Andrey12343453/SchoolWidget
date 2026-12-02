package com.schoolwidget
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.*
class MainActivity:Activity() {
 private val days=listOf("Пн","Вт","Ср","Чт","Пт","Сб","Вс")
 private var selectedDay=1
 private lateinit var list:LinearLayout
 private lateinit var dayBar:LinearLayout
 private lateinit var info:TextView
 private var data=mutableMapOf<Int,MutableList<Lesson>>()
 override fun onCreate(savedInstanceState:Bundle?) { super.onCreate(savedInstanceState); data=ScheduleStore.load(this); window.statusBarColor=Color.rgb(11,11,16); window.navigationBarColor=Color.rgb(11,11,16); buildUi(); render() }
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
 private fun label(s:String,size:Float,color:Int,bold:Boolean=false)=TextView(this).apply { text=s;textSize=size;setTextColor(color);if(bold)setTypeface(null,android.graphics.Typeface.BOLD) }
 private fun buildUi() {
  val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(20),dp(18),dp(18));setBackgroundColor(Color.rgb(11,11,16)) }
  root.addView(label("School Widget",27f,Color.WHITE,true));root.addView(label("Твоё расписание — всегда на главном экране",13f,0xFFAAAABB.toInt()))
  val settings=Button(this).apply {
   text="⚙ Настроить виджет"
   setTextColor(Color.WHITE)
   setBackgroundColor(0xFF34345A.toInt())
   setOnClickListener{showWidgetSettings()}
  }
  root.addView(settings,LinearLayout.LayoutParams(-1,dp(46)).apply{topMargin=dp(12)})
  dayBar=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL;setPadding(0,dp(18),0,dp(12)) };root.addView(dayBar)
  info=label("",13f,0xFF55D98A.toInt());root.addView(info)
  val add=Button(this).apply { text="+ Добавить урок";setTextColor(Color.WHITE);setBackgroundColor(0xFF34345A.toInt());setOnClickListener{addLesson()} }
  root.addView(add,LinearLayout.LayoutParams(-1,dp(50)).apply{topMargin=dp(12)})
  val scroll=ScrollView(this);list=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL};scroll.addView(list);root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
  val hint=label("Удерживай пустое место на экране → Виджеты → School Widget. Виджет можно растягивать за края.",12f,0xFF9999A8.toInt());hint.setPadding(0,dp(12),0,0);root.addView(hint);setContentView(root)
 }
 private fun render() {
  dayBar.removeAllViews()
  days.forEachIndexed{idx,name->val d=idx+1;val b=label(name,13f,if(d==selectedDay)Color.WHITE else 0xFFAAAAAA.toInt()).apply{gravity=Gravity.CENTER;setPadding(dp(7),dp(10),dp(7),dp(10));setBackgroundColor(if(d==selectedDay)0xFF41417A.toInt() else 0xFF202027.toInt());setOnClickListener{selectedDay=d;render()}};dayBar.addView(b,LinearLayout.LayoutParams(0,dp(40),1f).apply{marginEnd=dp(3)})}
  list.removeAllViews();val lessons=data[selectedDay]?:mutableListOf();info.text=if(lessons.isEmpty())"Пока нет уроков на этот день" else "Уроков: ${lessons.size}"
  lessons.forEachIndexed{idx,l->val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(12),dp(10),dp(8),dp(10));setBackgroundColor(0xFF1B1B23.toInt())};row.addView(label("${l.start}–${l.end}   ${l.subject}",15f,Color.WHITE,idx==0),LinearLayout.LayoutParams(0,-2,1f));val del=label("✕",18f,0xFFFF7777.toInt()).apply{setPadding(dp(12),dp(4),dp(8),dp(4));setOnClickListener{data[selectedDay]?.removeAt(idx);persist();render()}};row.addView(del);list.addView(row,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(7)})}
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
  val names= arrayOf("Золотой","Синий","Фиолетовый","Изумрудный","Графитовый")
  val keys= arrayOf("amber","blue","purple","emerald","graphite")
  val current=prefs.getString("widget_theme","amber") ?: "amber"
  val selected=keys.indexOf(current).coerceAtLeast(0)
  val panel=LinearLayout(this).apply {
   orientation=LinearLayout.VERTICAL
   setPadding(dp(20),dp(8),dp(20),dp(4))
  }
  panel.addView(label("ЦВЕТ ВИДЖЕТА",12f,0xFF888899.toInt(),true))
  val group=RadioGroup(this).apply{orientation=RadioGroup.VERTICAL}
  names.forEachIndexed{index,name->
   val radio=RadioButton(this).apply{
    text=name
    textSize=15f
    setTextColor(Color.WHITE)
    id=1000+index
    isChecked=index==selected
   }
   group.addView(radio)
  }
  panel.addView(group)
  val glass=CheckBox(this).apply{
   text="Жидкое стекло"
   textSize=15f
   setTextColor(Color.WHITE)
   isChecked=prefs.getBoolean("widget_glass",true)
  }
  panel.addView(glass)
  panel.addView(label("Выключи стекло, чтобы получить более матовый и спокойный фон.",12f,0xFF9999A8.toInt()))
  panel.addView(label("РАЗМЕР ТЕКСТА",12f,0xFF888899.toInt(),true))
  val sizeGroup=RadioGroup(this).apply{orientation=RadioGroup.VERTICAL}
  val sizes=arrayOf("Компактный","Обычный","Крупный")
  val savedSize=prefs.getInt("widget_text_size",1).coerceIn(0,2)
  sizes.forEachIndexed{index,name->
   sizeGroup.addView(RadioButton(this).apply{
    text=name
    textSize=14f
    setTextColor(Color.WHITE)
    id=2000+index
    isChecked=index==savedSize
   })
  }
  panel.addView(sizeGroup)

  AlertDialog.Builder(this)
   .setTitle("Кастомизация виджета")
   .setView(panel)
   .setNegativeButton("Отмена",null)
   .setPositiveButton("Применить"){_,_->
    val index=(group.checkedRadioButtonId-1000).coerceIn(0,keys.lastIndex)
    prefs.edit().putString("widget_theme",keys[index]).putBoolean("widget_glass",glass.isChecked).putInt("widget_text_size",(sizeGroup.checkedRadioButtonId-2000).coerceIn(0,2)).apply()
    ScheduleWidget.updateAll(this)
    Toast.makeText(this,"Внешний вид виджета обновлён",Toast.LENGTH_SHORT).show()
   }.show()
 }

 private fun valid(v:String)=Regex("^([01]?[0-9]|2[0-3]):[0-5][0-9]$").matches(v)
 private fun persist(){ScheduleStore.save(this,data.mapValues{it.value.toList()})}
}
