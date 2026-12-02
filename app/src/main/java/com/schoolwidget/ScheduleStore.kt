package com.schoolwidget
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
object ScheduleStore {
 private const val PREFS="school_widget_prefs"
 private const val KEY="schedule_json"
 fun load(context:Context):MutableMap<Int,MutableList<Lesson>> {
  val result=mutableMapOf<Int,MutableList<Lesson>>()
  for(day in 1..7) result[day]=mutableListOf()
  val raw=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getString(KEY,null)?:return result
  try { val root=JSONObject(raw); for(day in 1..7) {
   val arr=root.optJSONArray(day.toString())?:JSONArray()
   val lessons=mutableListOf<Lesson>()
   for(i in 0 until arr.length()) { val item=arr.optJSONObject(i)?:continue; lessons.add(Lesson(item.optString("subject"),item.optString("start"),item.optString("end"))) }
   result[day]=lessons.sortedBy{it.start}.toMutableList()
  }} catch(_:Exception) {}
  return result
 }
 fun save(context:Context,data:Map<Int,List<Lesson>>) {
  val root=JSONObject()
  for(day in 1..7) { val arr=JSONArray(); (data[day]?:emptyList()).sortedBy{it.start}.forEach { l->arr.put(JSONObject().put("subject",l.subject).put("start",l.start).put("end",l.end)) }; root.put(day.toString(),arr) }
  context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putString(KEY,root.toString()).apply()
  ScheduleWidget.updateAll(context)
 }
}
