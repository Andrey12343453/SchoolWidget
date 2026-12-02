package com.schoolwidget
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
class ScheduleWidget:AppWidgetProvider() {
 override fun onUpdate(context:Context,manager:AppWidgetManager,ids:IntArray){ids.forEach{updateOne(context,manager,it)}}
 companion object {
  private val lines=intArrayOf(R.id.line1,R.id.line2,R.id.line3,R.id.line4,R.id.line5,R.id.line6,R.id.line7,R.id.line8)
  fun updateAll(context:Context){val m=AppWidgetManager.getInstance(context);m.getAppWidgetIds(ComponentName(context,ScheduleWidget::class.java)).forEach{updateOne(context,m,it)}}
  private fun updateOne(context:Context,m:AppWidgetManager,id:Int) {
   val v=RemoteViews(context.packageName,R.layout.widget_schedule);val c=Calendar.getInstance()
   val day=when(c.get(Calendar.DAY_OF_WEEK)){Calendar.MONDAY->1;Calendar.TUESDAY->2;Calendar.WEDNESDAY->3;Calendar.THURSDAY->4;Calendar.FRIDAY->5;Calendar.SATURDAY->6;else->7}
   val names=arrayOf("","Понедельник","Вторник","Среда","Четверг","Пятница","Суббота","Воскресенье")
   v.setTextViewText(R.id.widget_title,"Расписание");v.setTextViewText(R.id.widget_date,names[day]+", "+SimpleDateFormat("d MMM",Locale("ru")).format(c.time))
   val lessons=ScheduleStore.load(context)[day]?: mutableListOf();val now=String.format(Locale.US,"%02d:%02d",c.get(Calendar.HOUR_OF_DAY),c.get(Calendar.MINUTE));val next=lessons.firstOrNull{it.end>now}
   val countdown=if(next==null){if(lessons.isEmpty())"Добавь уроки в приложении" else "На сегодня уроки закончились"}else if(next.start>now){val a=now.split(":").map{it.toInt()};val b=next.start.split(":").map{it.toInt()};"До ${next.subject}: ${b[0]*60+b[1]-a[0]*60-a[1]} мин"}else "Сейчас: ${next.subject} до ${next.end}"
   v.setTextViewText(R.id.widget_countdown,countdown)
   lines.forEachIndexed{i,res->v.setTextViewText(res,lessons.getOrNull(i)?.let{"${it.start}  ${it.subject}"}?:"")}
   m.updateAppWidget(id,v)
  }
 }
}
