package br.com.xwatch.xs1

import android.content.Context
import android.widget.*
import java.time.Instant
import java.time.ZoneId

internal class HealthScreen(context:Context,changePeriod:(Int)->Unit,sync:()->Unit,export:()->Unit):LinearLayout(context){
    private val ui=ProductUi(context)
    private val periods=mutableListOf<TextView>()
    private val charts=mutableListOf<HealthChart>()
    private val values=mutableListOf<TextView>()
    private val notes=mutableListOf<TextView>()
    private val syncButton=ui.action("Sincronizar histórico",true,"sync",sync)
    private val progress=ui.label("",13f,ui.muted)
    init{
        orientation=VERTICAL
        ui.add(this,ui.label("Saúde",26f,ui.ink,true),16)
        val segment=ui.row().apply{background=ui.shape(radius=16)}
        listOf("Hoje","7D","30D").forEachIndexed{i,title->
            val item=ui.action(title){changePeriod(listOf(1,7,30)[i]);selectPeriod(listOf(1,7,30)[i])}
            periods.add(item);ui.weighted(segment,item,if(i<2)4 else 0)
        }
        ui.add(this,segment,16)
        ui.add(this,syncButton,8);ui.add(this,progress,12)
        listOf("Passos","Frequência cardíaca","SpO₂","Estresse").forEachIndexed{i,title->
            val card=ui.panel()
            ui.add(card,ui.label(title,17f,ui.ink,true),8)
            val value=ui.number("—",27f);values.add(value);ui.add(card,value,6)
            val note=ui.label("Sem registros",12f,ui.muted);notes.add(note);ui.add(card,note,5)
            val chart=HealthChart(context).apply{label="";compact=true}
            charts.add(chart);card.addView(chart,LayoutParams(-1,ui.dp(if(i==0)100 else 88)))
            ui.add(this,card,10)
        }
        ui.add(this,ui.action("Exportar histórico",false,click=export),8)
        selectPeriod(7)
    }
    fun selectPeriod(days:Int){
        periods.forEachIndexed{i,v->
            val selected=listOf(1,7,30)[i]==days
            v.background=ui.touch(if(selected)ui.accent else ui.surface)
            v.setTextColor(if(selected)android.graphics.Color.WHITE else ui.ink);v.isSelected=selected
        }
    }
    fun renderState(s:BleSession.Snapshot){
        ui.enabled(syncButton,s.ready&&s.bulk)
        progress.text=if(s.syncing) s.syncProgress else when {
            s.sync.startsWith("Histórico atualizado") -> s.sync
            s.sync.startsWith("Histórico parcial") -> s.sync
            s.sync.startsWith("Sincronização interrompida")||s.sync.startsWith("Resposta v3 incompatível")||s.sync.startsWith("Tempo limite") -> "Histórico não concluído"
            s.syncProgress.startsWith("Histórico parcial")||s.syncProgress.startsWith("Atualização parcial") -> s.syncProgress
            else -> ""
        }
        progress.visibility=if(progress.text.isEmpty())android.view.View.GONE else android.view.View.VISIBLE
    }
    fun renderHistory(rows:List<CompanionStore.Snapshot>,metrics:List<CompanionStore.StoredMetric>,sports:List<CompanionStore.StoredSport>){
        val instant=rows.groupBy{Instant.ofEpochMilli(it.capturedAt).atZone(ZoneId.systemDefault()).toLocalDate().toString()}
        for(i in 0..3){
            val history=when(i){
                0 -> sports.associate{it.date to listOf(it.steps.toFloat())}
                else -> metrics.filter{it.type==listOf(0,3,1,2)[i]}.groupBy{it.date}.mapValues{(_,v)->v.map{it.value.toFloat()}}
            }
            val fallback=when(i){
                0->instant.mapValues{(_,v)->listOf(v.maxBy{it.capturedAt}.steps.toFloat())}
                1->instant.mapValues{(_,v)->v.mapNotNull{it.heartRate?.toFloat()}}
                else->emptyMap()
            }
            // Do not mix sampled instant observations with synced data in one series.
            val chosen=(if(history.isNotEmpty())history else fallback).filterValues{it.isNotEmpty()}.toSortedMap()
            val points=chosen.values.flatten()
            charts[i].points=chosen.map{(date,v)->HealthChart.Point(date.takeLast(5),v.average().toFloat())}
            values[i].text=if(points.isEmpty())"—" else if(i==0)java.text.NumberFormat.getIntegerInstance().format(points.sum().toLong()) else "${points.average().toInt()}${if(i==1)" bpm" else if(i==2)"%" else ""}"
            notes[i].text=if(points.isEmpty())"Sem registros neste período" else {
                val stats=if(i==0)"Total de ${chosen.size} dia(s)" else "Mín ${points.minOrNull()?.toInt()} · Máx ${points.maxOrNull()?.toInt()}"
                "$stats · ${if(history.isNotEmpty())"Histórico do relógio" else "Consultas instantâneas"}"
            }
        }
    }
}

