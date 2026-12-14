package com.hanzi.voicelab

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.os.Bundle
import android.provider.MediaStore
import android.text.InputFilter
import android.text.InputType
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.*
import com.hanzi.voicelab.core.*
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

class MainActivity:Activity(){
    private val bg=Color.parseColor("#0D111B");private val panel=Color.parseColor("#171F2E");private val stroke=Color.parseColor("#29374A")
    private val fg=Color.parseColor("#F4F7FC");private val muted=Color.parseColor("#A8B5C9");private val accent=Color.parseColor("#A7F3D0")
    private lateinit var root:LinearLayout;private lateinit var script:EditText;private lateinit var lang:Spinner;private lateinit var voice:Spinner;private lateinit var preset:Spinner
    private lateinit var characterPicker:CharacterPicker;private lateinit var voiceOnly:Switch;private lateinit var referenceMix:Switch;private lateinit var layering:Switch;private lateinit var auto:Switch;private lateinit var analyse:Button;private lateinit var gen:Button;private lateinit var cancelBtn:Button;private lateinit var play:Button;private lateinit var save:Button
    private lateinit var planText:TextView;private lateinit var countText:TextView;private lateinit var status:TextView;private lateinit var progress:ProgressBar
    private lateinit var format:Spinner;private lateinit var outro:Spinner;private lateinit var custom:LinearLayout;private val settings=linkedMapOf<String,SeekBar>();private lateinit var exports:LinearLayout
    private val worker=Executors.newSingleThreadExecutor();private var cancel=AtomicBoolean(false);private var busy=false;private var destroyed=false
    private var installedPacks:List<VoicePack> = emptyList();private lateinit var importPacks:Button
    private var listings:List<VoiceListing> = emptyList();private lateinit var libraryPacks:Button;private lateinit var componentsButton:Button
    private var plan:ScriptPlan?=null;private var result:RenderResult?=null;private var player:MediaPlayer?=null
    private val kbps=listOf(128,192,256,320);private val outroSeconds=listOf(0,3,6)
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState)
        pendingComponent=savedInstanceState?.getString("pendingComponent")?.takeIf{it in ModelComponents.ids}
        installedPacks=VoicePacks.installed(File(filesDir,"voice-packs"))
        listings=loadCatalogue()
        window.statusBarColor=bg;window.navigationBarColor=bg;window.decorView.systemUiVisibility=0
        val sc=ScrollView(this).apply{isFillViewport=true;setBackgroundColor(bg);clipToPadding=false}
        root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(18),dp(18),dp(28))};sc.addView(root);setContentView(sc)
        sc.setOnApplyWindowInsetsListener{v,insets->if(android.os.Build.VERSION.SDK_INT>=30){val system=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout());v.setPadding(system.left,system.top,system.right,system.bottom)};insets}
        val header=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        val mark=text("≋",34,accent,true).apply{gravity=Gravity.CENTER;background=rounded(panel,18);layoutParams=LinearLayout.LayoutParams(dp(54),dp(54))};header.addView(mark)
        val h=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(12),0,0,0)};h.addView(text("HANZI",26,fg,true));h.addView(text("VOICE LAB  /  DIRECT 1.7",11,muted,true));header.addView(h);root.addView(header);space(root,12)
        root.addView(text(if(RuntimeAvailability.installed)"●  OFFLINE  •  Tekst → miks → MP3" else "●  MODULAR BASE  •  Instalo motorin",13,accent,true));componentsButton=button("Komponentët offline / Shkarko",true){showComponents()};root.addView(componentsButton);space(root,18)
        val input=card("01   WRITE TEXT","Shkruaj narracionin ose dialogun.")
        script=EditText(this).apply{setTextColor(fg);setHintTextColor(muted);hint="Narrator: The night was silent.\nAlex: Did you hear that?\nMia: It was only the wind.";textSize=16f;gravity=Gravity.TOP or Gravity.START;minLines=6;maxLines=12;inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;setPadding(dp(14),dp(12),dp(14),dp(12));background=rounded(bg,12,stroke);filters=arrayOf(InputFilter.LengthFilter(ScriptDirector.MAX_CHARS))}
        input.addView(script,LinearLayout.LayoutParams(-1,-2));space(input,8);countText=text("0 / ${ScriptDirector.MAX_CHARS}",12,muted);input.addView(countText)
        val settingsCard=card("02   VOICE & MIX","Zgjidh gjuhën, zërin dhe miksimin.")
        lang=selector(Language.entries.map{it.label});field(settingsCard,"Gjuha",lang)
        voice=selector(Voices.pocket.map{it.name});field(settingsCard,"Zëri bazë",voice);voice.setSelection(0)
        characterPicker=addCharacterPicker(settingsCard,VoiceChoice(CharacterVoice.NONE)){if(::planText.isInitialized)invalidatePlan()}
        settingsCard.addView(text("Shkarko vetëm zërin që do. Pas importit dhe testit lokal, punon offline. Katalogu përditësohet pa APK tjetër.",12,muted));space(settingsCard,8)
        importPacks=button("Importo Voice Packs (.zip)",false){choosePacks()};settingsCard.addView(importPacks)
        libraryPacks=button("Biblioteka e zërave / Shkarko",false){showVoiceLibrary()};settingsCard.addView(libraryPacks)
        settingsCard.addView(button("Kategoritë / zërat e instaluar",false){showCategories()})
        voiceOnly=Switch(this).apply{text="Vetëm zëri (pa muzikë)";setTextColor(fg);isChecked=false;textSize=14f};settingsCard.addView(voiceOnly)
        referenceMix=Switch(this).apply{text="Original Cold Voice Mix";setTextColor(fg);isChecked=true;textSize=14f};settingsCard.addView(referenceMix)
        settingsCard.addView(text("Motori origjinal 44.1 kHz. Çaktivizo për 17 profilet e Cinematic 1.1.",12,muted));space(settingsCard,8)
        preset=selector(ReferenceProfiles.choices.map{it.title});field(settingsCard,"Preset-i bazë",preset);preset.setSelection(0)
        settingsCard.addView(text("Pocket TTS: 3 referencat e provës së fundit, të përpunuara lokalisht. Vetëm tekst anglisht; Kokoro dhe shqip Edon mbeten në dispozicion.",12,muted));space(settingsCard,8)
        auto=Switch(this).apply{text="Text Recognition · automatik";setTextColor(fg);isChecked=true;textSize=14f};settingsCard.addView(auto);settingsCard.addView(text("Ndan folësit dhe zgjedh miksimet sipas strukturës dhe fjalëve kyçe. Nuk përdor model gjuhësor cloud.",12,muted));space(settingsCard,8)
        layering=Switch(this).apply{text="Shtresëzim automatik i zërave";setTextColor(fg);isChecked=false;textSize=14f};settingsCard.addView(layering)
        settingsCard.addView(text("Një performancë dytësore në kulmet dramatike. Shqip: i njëjti zë me shtresë DSP.",12,muted));space(settingsCard,8)
        analyse=button("Analizo tekstin",false){showPlan()};settingsCard.addView(analyse)
        planText=text("Plani ende nuk është analizuar.",13,muted);space(settingsCard,8);settingsCard.addView(planText)
        val edit=button("Shiko / ndrysho segmentet",false){editPlan()};settingsCard.addView(edit)
        val advanced=card("03   MIXER","Kontrollet e efektit mbi preset-et.")
        custom=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;visibility=View.GONE}
        advanced.addView(button("Kontrollet e avancuara  ▾",false){custom.visibility=if(custom.visibility==View.VISIBLE)View.GONE else View.VISIBLE});advanced.addView(custom)
        slider("Character FX",0,100,100,"%")
        slider("Intensity",0,150,100,"%")
        slider("Bass",0,200,100,"%")
        slider("Reverb / space",0,200,100,"%")
        slider("Music",0,200,100,"%")
        slider("Speed",70,130,100,"%")
        slider("Pitch",-5,5,0," st")
        format=selector(kbps.map{"$it kbps · stereo MP3"});format.setSelection(2);field(advanced,"Cilësia MP3",format)
        outro=selector(listOf("Pa outro","Dark Outro · 3 s","Dark Outro · 6 s"));outro.setSelection(1);field(advanced,"Fundi instrumental",outro)
        val render=card("04   GENERATE","Gjenerim lokal në CPU. MP3 kontrollohet me dekodim.")
        gen=button("▶   GENERATE MP3",true){startRender()};render.addView(gen)
        progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=100;visibility=View.GONE};render.addView(progress,LinearLayout.LayoutParams(-1,dp(8)).apply{topMargin=dp(12)})
        status=text("Gati për tekstin tënd.",13,muted);space(render,8);render.addView(status)
        cancelBtn=button("Anulo",false){cancel.set(true);status.text="Duke anuluar pas segmentit aktual…"}.apply{visibility=View.GONE};render.addView(cancelBtn)
        val actions=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
        play=button("▶  Dëgjo",false){togglePlayback()}.apply{isEnabled=false};save=button("Ruaj MP3",false){saveResult()}.apply{isEnabled=false}
        actions.addView(play,LinearLayout.LayoutParams(0,-2,1f));actions.addView(save,LinearLayout.LayoutParams(0,-2,1f).apply{leftMargin=dp(8)});render.addView(actions)
        val library=card("05   LIBRARY","Skedarët e eksportuar në aplikacion.");exports=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL};library.addView(exports);refreshLibrary()
        val listener=object:android.widget.AdapterView.OnItemSelectedListener{override fun onNothingSelected(parent:AdapterView<*>?){};override fun onItemSelected(parent:AdapterView<*>?,view:View?,position:Int,id:Long){if(parent===lang){voice.adapter=adapter(Voices.list(language()).map{it.name});voice.setSelection(if(language()==Language.EN)13 else 0)};invalidatePlan()}}
        lang.onItemSelectedListener=listener;voice.onItemSelectedListener=listener;preset.onItemSelectedListener=listener
        auto.setOnCheckedChangeListener{_,_->invalidatePlan()};layering.setOnCheckedChangeListener{_,_->invalidatePlan()}
        referenceMix.setOnCheckedChangeListener{_,_->preset.adapter=adapter(presetChoices().map{it.title});preset.setSelection(if(referenceMix.isChecked)0 else Presets.all.indexOfFirst{it.id=="cinematic_director"});invalidatePlan()}
        script.addTextChangedListener(object:TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){countText.text="${s?.length?:0} / ${ScriptDirector.MAX_CHARS}";invalidatePlan()};override fun afterTextChanged(s:Editable?){} })
        script.setText(savedInstanceState?.getString("script")?:getPreferences(MODE_PRIVATE).getString("draft",""));lang.setSelection(savedInstanceState?.getInt("language")?:0)
    }
    private fun dp(v:Int)=(v*resources.displayMetrics.density).roundToInt()
    private fun rounded(color:Int,r:Int,border:Int?=null)=GradientDrawable().apply{setColor(color);cornerRadius=dp(r).toFloat();border?.let{setStroke(dp(1),it)}}
    private fun text(s:String,size:Int=14,color:Int=fg,bold:Boolean=false)=TextView(this).apply{text=s;textSize=size.toFloat();setTextColor(color);if(bold)setTypeface(Typeface.DEFAULT,Typeface.BOLD);setLineSpacing(dp(2).toFloat(),1f)}
    private fun space(p:LinearLayout,h:Int){p.addView(View(this),LinearLayout.LayoutParams(1,dp(h)))}
    private fun card(title:String,subtitle:String):LinearLayout=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;background=rounded(panel,18,stroke);setPadding(dp(15),dp(15),dp(15),dp(14));addView(text(title,15,fg,true));space(this,5);addView(text(subtitle,12,muted));space(this,12);root.addView(this,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(14)})}
    private fun button(label:String,primary:Boolean,action:()->Unit)=Button(this).apply{text=label;isAllCaps=false;textSize=14f;setTextColor(if(primary)bg else accent);background=rounded(if(primary)accent else bg,12,if(primary)null else stroke);minHeight=dp(48);setPadding(dp(10),dp(10),dp(10),dp(10));layoutParams=LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(7)};setOnClickListener{action()}}
    private fun adapter(labels:List<String>)=object:ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,labels){override fun getView(p:Int,v:View?,g:android.view.ViewGroup):View=super.getView(p,v,g).apply{(this as? TextView)?.setTextColor(fg)};override fun getDropDownView(p:Int,v:View?,g:android.view.ViewGroup):View=super.getDropDownView(p,v,g).apply{setBackgroundColor(panel);(this as? TextView)?.setTextColor(fg)}}.apply{setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)}
    private fun selector(labels:List<String>)=Spinner(this).apply{adapter=adapter(labels);background=rounded(bg,10,stroke);setPadding(dp(10),0,dp(10),0);minimumHeight=dp(48)}
    private data class VoiceChoice(val profile:CharacterVoice,val pack:VoicePack?=null){
        val title:String get()=pack?.let{"${it.title} (local RVC)"}?:profile.title
        val category:String get()=pack?.category?:profile.category
    }
    private fun allChoices()=CharacterVoice.entries.map{VoiceChoice(it)}+installedPacks.map{VoiceChoice(CharacterVoice.NONE,it)}
    private fun availableCategories()=VoicePacks.categories.filter{cat->allChoices().any{it.category==cat}}
    private fun choicesIn(category:String)=allChoices().filter{it.category==category}
    private class CharacterPicker(val category:Spinner,val voice:Spinner,var choices:List<VoiceChoice>,var categories:List<String>){
        fun selected()=choices.getOrNull(voice.selectedItemPosition)?:choices.first()
    }
    private fun refreshPicker(picker:CharacterPicker,initial:VoiceChoice){
        picker.categories=availableCategories();picker.choices=choicesIn(initial.category)
        picker.category.adapter=adapter(picker.categories);picker.category.setSelection(picker.categories.indexOf(initial.category).coerceAtLeast(0))
        picker.voice.adapter=adapter(picker.choices.map{it.title});picker.voice.setSelection(picker.choices.indexOf(initial).coerceAtLeast(0))
    }
    private fun addCharacterPicker(parent:LinearLayout,initial:VoiceChoice,changed:()->Unit):CharacterPicker {
        val groups=availableCategories();val choices=choicesIn(initial.category);val cat=selector(groups)
        cat.setSelection(groups.indexOf(initial.category));field(parent,"Voice category",cat)
        val fx=selector(choices.map{it.title});fx.setSelection(choices.indexOf(initial).coerceAtLeast(0));field(parent,"Character voice",fx)
        val picker=CharacterPicker(cat,fx,choices,groups)
        val listener=object:AdapterView.OnItemSelectedListener{
            override fun onNothingSelected(parent:AdapterView<*>?){}
            override fun onItemSelected(parent:AdapterView<*>?,view:View?,position:Int,id:Long){
                if(parent===cat){val group=picker.categories.getOrNull(position)?:return
                    if(picker.choices.first().category!=group){picker.choices=choicesIn(group);fx.adapter=adapter(picker.choices.map{it.title});fx.setSelection(0)}
                };changed()
            }
        }
        cat.onItemSelectedListener=listener;fx.onItemSelectedListener=listener;return picker
    }
    private fun catalogueFile()=android.util.AtomicFile(File(filesDir,"voice-catalog.tsv"))
    private fun loadCatalogue():List<VoiceListing>{
        val builtIn=runCatching{assets.open("voice-catalog.tsv").use{VoiceCatalogue.read(it)}}.getOrDefault(emptyList())
        val local=runCatching{catalogueFile().openRead().use{VoiceCatalogue.read(it)}}.getOrDefault(emptyList())
        return VoiceCatalogue.merge(builtIn,local)
    }
    private fun chooseCatalogue(){
        if(busy)return
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="*/*"},1402)
    }
    private fun importCatalogue(uri:android.net.Uri){
        if(busy)return
        cancel=AtomicBoolean(false);val token=cancel;val previous=listings
        setBusy(true);status.text="Po kontrolloj katalogun..."
        worker.execute{
            var merged:List<VoiceListing>?=null;var error:String?=null
            try{
                val fresh=contentResolver.openInputStream(uri).use{VoiceCatalogue.read(requireNotNull(it))}
                require(fresh.isNotEmpty()){"Katalogu është bosh"}
                val next=VoiceCatalogue.merge(previous,fresh);check(!token.get()){"U anulua."}
                val store=catalogueFile();val output=store.startWrite()
                try{output.write(VoiceCatalogue.encode(next));store.finishWrite(output)}catch(t:Throwable){store.failWrite(output);throw t}
                merged=next
            }catch(t:Throwable){error=t.message?:t.javaClass.simpleName}
            runOnUiThread{if(!destroyed){merged?.let{listings=it};setBusy(false);status.text=error?.let{"Importi i katalogut: $it"}?:"Katalogu u përditësua: ${listings.size} paketa. APK-ja nuk ndryshoi."}}
        }
    }
    private data class LibraryRow(val title:String,val category:String,val profile:CharacterVoice?=null,val pack:VoicePack?=null,val listing:VoiceListing?=null){
        val label:String get()=title+"  •  "+when{pack!=null->"Instaluar";profile==CharacterVoice.VENOM_RVC->"Komponent RVC";profile!=null->"Efekt lokal";listing!=null&&listing.isAvailable()->"Shkarko · ${"%.1f".format(java.util.Locale.US,listing.modelBytes/1000000.0)} MB";else->"Link i skaduar"}
    }
    private fun libraryRows():List<LibraryRow>{
        val builtIn=CharacterVoice.entries.filter{it!=CharacterVoice.NONE}.map{LibraryRow(it.title,it.category,profile=it)}
        val installed=installedPacks.map{p->LibraryRow(p.title,p.category,pack=p,listing=listings.firstOrNull{it.id==p.id})}
        val available=listings.filter{e->installedPacks.none{it.id==e.id}}.map{LibraryRow(it.title,it.category,listing=it)}
        return (builtIn+installed+available).sortedWith(compareBy<LibraryRow>{VoicePacks.categories.indexOf(it.category)}.thenBy{it.title.lowercase()})
    }
    private fun showVoiceLibrary(){
        if(busy)return
        val rows=libraryRows()
        val panelView=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(10),dp(18),dp(4))}
        val summary=text("Paketa CPU të testuara, jo të certifikuara identike me origjinalin.",12,muted)
        panelView.addView(summary);space(panelView,8)
        val categories=listOf("Të gjitha")+VoicePacks.categories;val group=selector(categories);panelView.addView(group)
        val search=EditText(this).apply{hint="Kërko zërin";setTextColor(fg);setHintTextColor(muted);setSingleLine(true);inputType=InputType.TYPE_CLASS_TEXT}
        panelView.addView(search);val list=ListView(this);panelView.addView(list,LinearLayout.LayoutParams(-1,dp(360)))
        var shown:List<LibraryRow> = emptyList()
        fun refresh(){
            val cat=categories[group.selectedItemPosition.coerceIn(0,categories.lastIndex)]
            val q=search.text.toString().trim()
            shown=rows.filter{(cat=="Të gjitha"||it.category==cat)&&(q.isEmpty()||it.title.contains(q,ignoreCase=true))}
            list.adapter=object:ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,shown.map{it.label}){
                override fun getView(p:Int,v:View?,g:android.view.ViewGroup):View=super.getView(p,v,g).apply{(this as? TextView)?.setTextColor(fg)}
            }
            summary.text="${shown.size} rezultate · ${listings.size} paketa në katalog · ${installedPacks.size} të importuara"
        }
        group.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onNothingSelected(parent:AdapterView<*>?){};override fun onItemSelected(parent:AdapterView<*>?,view:View?,position:Int,id:Long){refresh()}}
        search.addTextChangedListener(object:TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){refresh()};override fun afterTextChanged(s:Editable?){} })
        val dialog=AlertDialog.Builder(this).setTitle("Voice Library").setView(panelView).setNegativeButton("Mbyll",null).setNeutralButton("Importo katalog"){_,_->chooseCatalogue()}.setPositiveButton("Importo ZIP"){_,_->choosePacks()}.create()
        list.setOnItemClickListener{_,_,position,_->shown.getOrNull(position)?.let{dialog.dismiss();showLibraryRow(it)}}
        dialog.show();refresh()
    }
    private fun useLibraryChoice(choice:VoiceChoice){
        refreshPicker(characterPicker,choice);invalidatePlan();status.text="Zëri i zgjedhur: ${choice.title}"
    }
    private fun showLibraryRow(row:LibraryRow){
        if(busy)return
        row.profile?.let{useLibraryChoice(VoiceChoice(it));return}
        row.pack?.let{pack->
            AlertDialog.Builder(this).setTitle(pack.title).setMessage("Instaluar · ${"%.1f".format(java.util.Locale.US,pack.modelBytes/1000000.0)} MB\n${pack.category}\n${pack.license}\nGjenerim offline.").setNegativeButton("Mbyll",null).setPositiveButton("Përdor"){_,_->useLibraryChoice(VoiceChoice(CharacterVoice.NONE,pack))}.setNeutralButton("Fshi"){_,_->confirmRemove(pack)}.show()
            return
        }
        val listing=row.listing?:return
        val available=listing.isAvailable()
        val detail="${listing.category}\nModeli: ${"%.1f".format(java.util.Locale.US,listing.modelBytes/1000000.0)} MB\nModel komuniteti; testuar në CPU, jo provë identiteti me origjinalin.\n"+(if(available)"Shkarko dhe instalo direkt brenda aplikacionit. Nuk nevojitet import manual." else "Lidhja ka skaduar. Importo një katalog të rifreskuar.")
        val builder=AlertDialog.Builder(this).setTitle(listing.title).setMessage(detail).setNegativeButton("Mbyll",null).setNeutralButton("Importo ZIP"){_,_->choosePacks()}
        if(available)builder.setPositiveButton("Shkarko"){_,_->
            if(!listing.isAvailable()){status.text="Lidhja ka skaduar; importo katalog të ri.";return@setPositiveButton}
            downloadVoice(listing)
        }else builder.setPositiveButton("Importo katalog"){_,_->chooseCatalogue()}
        builder.show()
    }
    private fun confirmRemove(pack:VoicePack){
        if(busy)return
        AlertDialog.Builder(this).setTitle("Fshi ${pack.title}?").setMessage("Fshihet vetëm ky model i importuar. Motori dhe zërat e tjerë nuk preken.").setNegativeButton("Anulo",null).setPositiveButton("Fshi"){_,_->
            if(busy)return@setPositiveButton
            val previous=characterPicker.selected()
            val error=runCatching{VoicePacks.remove(File(filesDir,"voice-packs"),pack.id)}.exceptionOrNull()
            installedPacks=VoicePacks.installed(File(filesDir,"voice-packs"))
            val choice=if(previous.pack!=null&&installedPacks.none{it.id==previous.pack.id})VoiceChoice(CharacterVoice.NONE) else previous
            refreshPicker(characterPicker,choice);invalidatePlan();status.text=error?.message?:"Modeli u fshi: ${pack.title}"
        }.show()
    }
    private var pendingComponent:String?=null
    private fun showComponents(){
        if(busy)return
        val manifest=try{ModelStore.manifest(this)}catch(t:Exception){status.text="Gabim në katalogun e komponentëve: $t";return}
        val ids=listOf("engine")+ModelComponents.ids
        val rootDir=ModelStore.root(this)
        val labels=ids.map{id->
            if(id=="engine")"Motori offline / bibliotekat · "+if(RuntimeAvailability.installed)"Instaluar" else "Shkarko APK"
            else {
                val state=if(ModelComponents.ready(rootDir,manifest,id))"Instaluar" else if(File(rootDir,id).exists())"Dëmtuar" else "Shkarko"
                "${ModelStore.titles[id]} · ${"%.1f".format(java.util.Locale.US,manifest.size(id)/1e6)} MB · $state"
            }
        }
        AlertDialog.Builder(this).setTitle("Komponentët offline").setItems(labels.toTypedArray()){_,n->showComponent(ids[n])}.setNegativeButton("Mbyll",null).setNeutralButton("Rifresko linket"){_,_->startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="*/*"},1404)}.show()
    }
    /** Credentials are held only for this activity session, never saved in the catalogue or logs. */
    private var downloadAccess:String?=null
    private fun authorizeDownloads(retry:()->Unit){
        if(destroyed)return
        val input=EditText(this).apply{
            hint="github_pat_…";setSingleLine(true);inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val dlg=AlertDialog.Builder(this).setTitle("Autorizo shkarkimet")
            .setMessage("GitHub kërkon autorizim për paketat Actions. Përdor një fine-grained token për repository voicelab me Actions: Read. Ruhet vetëm në këtë sesion. Gjenerimi nuk përdor internet.")
            .setView(input).setNegativeButton("Anulo",null)
            .setNeutralButton("Krijo token"){_,_->runCatching{startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://github.com/settings/personal-access-tokens/new")))}}
            .setPositiveButton("Vazhdo",null).create()
        dlg.setOnShowListener{
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
                val value=input.text.toString().trim()
                if(!DirectDownload.validToken(value)){input.error="Token i pavlefshëm";return@setOnClickListener}
                downloadAccess=value;input.text.clear();dlg.dismiss();retry()
            }
        }
        dlg.show()
    }
    private fun <T> runDownload(title:String,work:(String?,AtomicBoolean,(Int,String)->Unit)->T,done:(T)->Unit){
        if(busy||destroyed)return
        val credential=downloadAccess
        stopPlayback();cancel=AtomicBoolean(false);val task=cancel
        setBusy(true);progress.progress=0;status.text="Shkarkim: $title"
        worker.execute{
            try{
                val value=work(credential,task){percent,message->runOnUiThread{if(!destroyed){progress.progress=percent.coerceIn(0,100);status.text=message}}}
                runOnUiThread{if(!destroyed){setBusy(false);done(value)}}
            }catch(t:DirectDownload.AuthorizationRequired){
                runOnUiThread{if(!destroyed){setBusy(false);downloadAccess=null;status.text="GitHub kërkon autorizim.";if(!task.get())authorizeDownloads{runDownload(title,work,done)}}}
            }catch(t:Throwable){
                val detail=if(task.get())"Shkarkimi u anulua." else when(t){
                    is DirectDownload.DownloadFailed->t.message?:"Shkarkimi dështoi."
                    is java.io.IOException->"Lidhja ose skedari dështoi. Provo përsëri."
                    is IllegalArgumentException,is IllegalStateException->t.message?.take(240)?:"Verifikimi dështoi."
                    else->"Shkarkimi/instalimi dështoi: ${t.javaClass.simpleName}"
                }
                runOnUiThread{if(!destroyed){setBusy(false);status.text=detail;AlertDialog.Builder(this).setTitle("Shkarkimi nuk përfundoi").setMessage(detail).setPositiveButton("OK",null).show()}}
            }
        }
    }
    private fun downloadProgress(name:String,update:(Int,String)->Unit):(Long,Long)->Unit={n,total->
        val percent=if(total>0)(n*80/total).toInt().coerceIn(0,80) else 0
        update(percent,"Shkarkim · $name · ${"%.1f".format(java.util.Locale.US,n/1e6)} MB"+if(total>0)" / ${"%.1f".format(java.util.Locale.US,total/1e6)} MB" else "")
    }
    private fun downloadOneComponent(id:String,credential:String?,task:AtomicBoolean,update:(Int,String)->Unit):File{
        val ctx=applicationContext
        val m=ModelStore.manifest(ctx);val root=ModelStore.root(ctx)
        if(ModelComponents.ready(root,m,id))return ModelComponents.requireInstalled(root,m,id)
        val link=requireNotNull(ModelStore.downloads(ctx)[id]){"Lidhja mungon: $id"}
        require(link.available()){"Lidhja ka skaduar; rifresko katalogun."}
        val name=ModelStore.titles[id]?:id
        fun active(){check(!task.get()){"U anulua."}}
        return DirectDownload.read(link.url,credential,m.size(id)+16L*1024*1024,::active,downloadProgress(name,update)){input->
            ModelComponents.install(input,root,m,id,::active){n,total->
                if(n==total||n%20==0)update(80+20*n/total,"SHA-256 · $name · $n/$total")
            }
        }
    }
    private fun downloadVoice(listing:VoiceListing){
        if(busy)return
        if(!listing.isAvailable()){status.text="Lidhja ka skaduar; rifresko katalogun.";return}
        if(!RuntimeAvailability.installed){showComponent("engine");return}
        val dependencies=listOf("contentvec","rmvpe")
        val missing=try{dependencies.filterNot{ModelStore.ready(this,it)}}catch(t:Exception){status.text="Katalogu i komponentëve nuk lexohet.";return}
        fun begin(){
            runDownload(listing.title,{credential,task,update->
                fun active(){check(!task.get()){"U anulua."}}
                for(id in dependencies){active();downloadOneComponent(id,credential,task,update)}
                val ctx=applicationContext
                val sample=ModelStore.rvcTest(ctx)
                val content=File(ModelStore.ensureFolder(ctx,"contentvec",task){update(0,it)},"contentvec.onnx")
                val pitch=File(ModelStore.ensureFolder(ctx,"rmvpe",task){update(0,it)},"rmvpe.onnx")
                DirectDownload.read(listing.url,credential,listing.modelBytes+16L*1024*1024,::active,downloadProgress(listing.title,update)){input->
                    VoicePacks.install(input,File(filesDir,"voice-packs"),::active){pack->
                        require(pack.id==listing.id){"Paketa nuk është zëri i zgjedhur."}
                        VoiceCatalogue.verify(pack,listOf(listing))
                        update(92,"Test real i zërit në pajisje…")
                        RvcVoiceConverter(content,pitch,task,pack.model,pack.sampleRate,pack.targetPitchHz,pack.speakerId).use{converter->
                            val y=converter.convert(sample,1.0);require(y.rate==pack.sampleRate&&y.samples.isNotEmpty()&&y.samples.all{it.isFinite()})
                            require(y.samples.any{kotlin.math.abs(it)>.01f}){"Silent model output"}
                        }
                    }
                }
            }){pack->
                installedPacks=VoicePacks.installed(File(filesDir,"voice-packs"))
                useLibraryChoice(VoiceChoice(CharacterVoice.NONE,pack))
                status.text="Instaluar dhe testuar: ${pack.title}"
            }
        }
        if(missing.isEmpty())begin() else{
            val m=ModelStore.manifest(this);val bytes=missing.sumOf{m.size(it)}+listing.modelBytes
            AlertDialog.Builder(this).setTitle("Shkarko komponentët e nevojshëm").setMessage(missing.joinToString(", "){ModelStore.titles[it]?:it}+"\nBashkë me zërin: rreth ${"%.1f".format(java.util.Locale.US,bytes/1e6)} MB. Instalohen automatikisht.")
                .setNegativeButton("Anulo",null).setPositiveButton("Shkarko të nevojshmet"){_,_->begin()}.show()
        }
    }
    private fun launchEngineInstaller(){
        val file=EngineInstaller.readyFile(this)
        if(!file.isFile){status.text="Paketa e motorit mungon.";return}
        if(!packageManager.canRequestPackageInstalls()){
            status.text="Lejo instalimin nga ky aplikacion në Android."
            try{startActivityForResult(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,android.net.Uri.parse("package:$packageName")),1405)}
            catch(t:Exception){status.text="Leja e instalimit nuk u hap."}
            return
        }
        val uri=EngineInstaller.uri(this)
        try{
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply{clipData=android.content.ClipData.newRawUri("VoiceLab Engine",uri)})
            status.text="Konfirmo përditësimin në Android."
        }catch(t:Exception){status.text="Android nuk hapi instaluesin."}
    }
    private fun openComponentDownload(id:String){
        if(busy)return
        val link=try{ModelStore.downloads(this)[id]}catch(t:Exception){status.text="Katalogu nuk lexohet.";return}
        if(link==null||!link.available()){status.text="Lidhja e paketës mungon ose ka skaduar.";return}
        if(id=="engine"){
            if(RuntimeAvailability.installed)return
            runDownload("Motori offline",{credential,task,update->
                fun active(){check(!task.get()){"U anulua."}}
                val expected=EngineInstaller.expectedBytes(applicationContext)
                DirectDownload.read(link.url,credential,expected+2L*1024*1024,::active,downloadProgress("Motori offline",update)){input->
                    EngineInstaller.prepare(applicationContext,input,::active)
                }
            }){launchEngineInstaller()}
        }else runDownload(ModelStore.titles[id]?:id,{credential,task,update->
            downloadOneComponent(id,credential,task,update)
        }){status.text="Instaluar: ${ModelStore.titles[id]}";invalidatePlan()}
    }
    private fun showComponent(id:String){
        if(busy)return
        if(id=="engine"){
            if(RuntimeAvailability.installed){AlertDialog.Builder(this).setTitle("Motori offline").setMessage("Instaluar. Modelet zanore mbeten paketa të ndara.").setPositiveButton("OK",null).show();return}
            AlertDialog.Builder(this).setTitle("Instalo motorin offline").setMessage("Shkarko motorin direkt këtu. Aplikacioni verifikon SHA-256 dhe nënshkrimin, pastaj Android kërkon konfirmimin e instalimit. Mos çinstalo bazën.").setNegativeButton("Anulo",null).setPositiveButton("Shkarko"){_,_->openComponentDownload("engine")}.show()
            return
        }
        val manifest=ModelStore.manifest(this);val rootDir=ModelStore.root(this);val exists=File(rootDir,id).exists()
        val installed=ModelComponents.ready(rootDir,manifest,id)
        val dependency=when(id){"contentvec","rmvpe"->"\nNevojitet për të gjitha zërat RVC.";"venom"->"\nKërkon ContentVec + RMVPE.";"coldmix"->"\nVetëm për Original Cold Voice Mix.";else->"\nNevojitet vetëm për gjuhën/motorin përkatës."}
        val details="${if(installed)"Instaluar dhe verifikuar" else if(exists)"Paketa është dëmtuar" else "Jo instaluar"} · ${"%.1f".format(java.util.Locale.US,manifest.size(id)/1e6)} MB$dependency\nSkedarët origjinalë, pa quantizim të ri."
        val dialog=AlertDialog.Builder(this).setTitle(ModelStore.titles[id]).setMessage(details).setNegativeButton("Mbyll",null)
        if(exists)dialog.setNeutralButton("Fshi"){_,_->removeComponent(id)}
        if(!exists)dialog.setNeutralButton("Importo ZIP"){_,_->chooseComponent(id)}.setPositiveButton("Shkarko"){_,_->openComponentDownload(id)}
        dialog.show()
    }
    private fun chooseComponent(id:String){
        if(busy)return
        pendingComponent=id
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="*/*"},1403)
    }
    private fun installComponent(id:String,uri:android.net.Uri){
        if(busy)return
        stopPlayback();cancel=AtomicBoolean(false);val token=cancel;setBusy(true);status.text="Po kontrolloj paketën: ${ModelStore.titles[id]}"
        worker.execute{
            var failure:String?=null
            try{
                val m=ModelStore.manifest(applicationContext)
                contentResolver.openInputStream(uri).use{input->
                    ModelComponents.install(requireNotNull(input),ModelStore.root(applicationContext),m,id,{check(!token.get()){"U anulua."}}){n,total->
                        if(n==total||n%20==0)runOnUiThread{if(!destroyed){status.text="SHA-256 · $n/$total";progress.progress=n*100/total}}
                    }
                }
            }catch(t:Throwable){failure=t.message?:t.javaClass.simpleName}
            runOnUiThread{if(!destroyed){setBusy(false);status.text=failure?.let{"Importi dështoi: $it"}?:"Instaluar: ${ModelStore.titles[id]}";invalidatePlan()}}
        }
    }
    private fun removeComponent(id:String){
        if(busy)return
        AlertDialog.Builder(this).setTitle("Fshi ${ModelStore.titles[id]}?").setMessage("Fshihet vetëm ky komponent. Mund ta shkarkosh përsëri. Modelet e tjera nuk preken.").setNegativeButton("Anulo",null).setPositiveButton("Fshi"){_,_->
            setBusy(true);worker.execute{
                val failure=runCatching{ModelComponents.remove(ModelStore.root(applicationContext),id)}.exceptionOrNull()
                runOnUiThread{if(!destroyed){setBusy(false);invalidatePlan();status.text=failure?.message?:"Komponenti u fshi."}}
            }
        }.show()
    }
    private fun checkComponents(ids:Set<String>):Boolean{
        if(!RuntimeAvailability.installed){status.text="Instalo motorin e nënshkruar offline.";showComponent("engine");return false}
        val missing=try{ids.filterNot{ModelStore.ready(this,it)}}catch(t:Exception){status.text=t.message;return false}
        if(missing.isNotEmpty()){
            val message="Mungojnë: "+missing.joinToString(", "){ModelStore.titles[it]?:it}
            status.text=message;AlertDialog.Builder(this).setTitle("Instalo komponentët e nevojshëm").setMessage(message).setNegativeButton("Mbyll",null).setPositiveButton("Komponentët"){_,_->showComponents()}.show()
            return false
        }
        return true
    }
    private fun showCategories(){if(busy)return
        val counts=VoicePacks.categories.map{cat->val base=if(!RuntimeAvailability.installed)0 else when(cat){"Original voices"->Language.entries.filter{runCatching{ModelStore.ready(this,ModelStore.languageComponent(it))}.getOrDefault(false)}.sumOf{Voices.list(it).size};"Effects"->CharacterVoice.inCategory(cat).size;"Movies & TV"->if(runCatching{ModelStore.ready(this,"venom")&&ModelStore.ready(this,"contentvec")&&ModelStore.ready(this,"rmvpe")}.getOrDefault(false))1 else 0;else->0};val imported=installedPacks.count{it.category==cat};"$cat: ${base+imported} zëra/efekte lokale"}
        val detail=if(installedPacks.isEmpty())"Pa paketa të importuara." else installedPacks.joinToString("\n\n"){"${it.title} · ${it.category}\n${it.source}\n${it.license}"}
        AlertDialog.Builder(this).setTitle("Biblioteka offline").setMessage(counts.joinToString("\n")+"\n\n$detail\n\nKategoritë pa modele nuk janë të aktivizuara.").setPositiveButton("OK",null).show()
    }
    private fun choosePacks(){if(busy||!checkComponents(setOf("contentvec","rmvpe")))return;AlertDialog.Builder(this).setTitle("Import lokal").setMessage("Importo vetëm modele ONNX nga burime të besueshme, me leje përdorimi. Çdo paketë kontrollohet dhe testohet me zë real lokal para aktivizimit. Importi manual mbetet alternativë. Shkarkimi direkt bëhet nga biblioteka; gjenerimi dhe testi janë lokalë.").setNegativeButton("Anulo",null).setPositiveButton("Vazhdo"){_,_->startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="*/*";putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)},1401)}.show()}
    @Deprecated("Storage Access Framework result")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==1405){if(!busy&&packageManager.canRequestPackageInstalls())launchEngineInstaller();return}
        if(requestCode==1404){if(resultCode==RESULT_OK&&!busy)data?.data?.let{uri->runCatching{contentResolver.openInputStream(uri).use{ModelStore.refreshLinks(this,requireNotNull(it))}}.onSuccess{status.text="Lidhjet u përditësuan."}.onFailure{status.text="Gabim: ${it.message}"}};return}
        if(requestCode==1403){val id=pendingComponent;pendingComponent=null;if(resultCode==RESULT_OK&&!busy&&id!=null)data?.data?.let{installComponent(id,it)};return}
        if(requestCode==1402){if(resultCode==RESULT_OK&&!busy)data?.data?.let{importCatalogue(it)};return}
        if(requestCode!=1401||resultCode!=RESULT_OK||data==null||busy)return
        if(!checkComponents(setOf("contentvec","rmvpe")))return
        val uris=(data.clipData?.let{clip->(0 until clip.itemCount).map{clip.getItemAt(it).uri}}?:listOfNotNull(data.data)).distinct();if(uris.isEmpty())return
        stopPlayback();cancel=AtomicBoolean(false);val token=cancel;val expectedListings=listings;setBusy(true);status.text="Po verifikoj Voice Packs…"
        worker.execute{val failures=mutableListOf<String>();var count=0;var last:VoicePack?=null
            try{
                fun active(){check(!token.get()){ "U anulua." }}
                val sample=ModelStore.rvcTest(applicationContext)
                val content=File(ModelStore.ensureFolder(applicationContext,"contentvec",token){msg->runOnUiThread{if(!destroyed)status.text=msg}},"contentvec.onnx")
                val pitch=File(ModelStore.ensureFolder(applicationContext,"rmvpe",token){msg->runOnUiThread{if(!destroyed)status.text=msg}},"rmvpe.onnx")
                for((i,uri) in uris.withIndex()){active();runOnUiThread{if(!destroyed){status.text="Voice pack ${i+1}/${uris.size} · test lokal";progress.progress=i*100/uris.size}}
                    try{last=contentResolver.openInputStream(uri).use{input->VoicePacks.install(requireNotNull(input),File(filesDir,"voice-packs"),::active){pack->
                        VoiceCatalogue.verify(pack,expectedListings)
                        RvcVoiceConverter(content,pitch,token,pack.model,pack.sampleRate,pack.targetPitchHz,pack.speakerId).use{converter->
                            val y=converter.convert(sample,1.0);require(y.rate==pack.sampleRate&&y.samples.isNotEmpty()&&y.samples.all{it.isFinite()});require(y.samples.any{kotlin.math.abs(it)>.01f}){"Silent model output"}
                        }
                    }};count++}catch(t:Exception){if(token.get())throw t;failures.add("${i+1}: ${t.message?:t.javaClass.simpleName}")}
                }
            }catch(t:Throwable){failures.add(if(token.get())"U anulua." else t.message?:t.javaClass.simpleName)}
            runOnUiThread{if(!destroyed){installedPacks=VoicePacks.installed(File(filesDir,"voice-packs"));val choice=last?.let{p->installedPacks.firstOrNull{it.id==p.id}}?.let{VoiceChoice(CharacterVoice.NONE,it)}?:characterPicker.selected();refreshPicker(characterPicker,choice);invalidatePlan();setBusy(false);status.text="$count Voice Packs u instaluan. ${failures.size} probleme.";if(failures.isNotEmpty())AlertDialog.Builder(this).setTitle("Raporti i importit").setMessage(failures.joinToString("\n")).setPositiveButton("OK",null).show()}}
        }
    }
    private fun field(parent:LinearLayout,title:String,view:View){parent.addView(text(title,12,muted,true));space(parent,4);parent.addView(view,LinearLayout.LayoutParams(-1,-2));space(parent,10)}
    private fun slider(name:String,min:Int,max:Int,initial:Int,suffix:String){val label=text("$name   $initial$suffix",13,fg,true);custom.addView(label);val s=SeekBar(this).apply{this.max=max-min;progress=initial-min;tag=min;setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{override fun onProgressChanged(sb:SeekBar?,p:Int,fromUser:Boolean){label.text="$name   ${p+min}$suffix"};override fun onStartTrackingTouch(sb:SeekBar?){};override fun onStopTrackingTouch(sb:SeekBar?){} })};settings[name]=s;custom.addView(s)}
    private fun language()=Language.entries[lang.selectedItemPosition.coerceIn(0,Language.entries.lastIndex)]
    private fun controls(): MixControls {
        fun value(name: String): Double {
            val slider = settings.getValue(name)
            return (slider.progress + (slider.tag as Int)).toDouble()
        }
        return MixControls(value("Intensity") / 100.0, value("Bass") / 100.0,
            value("Reverb / space") / 100.0, value("Music") / 100.0,
            (value("Speed") / 100.0).toFloat(), value("Pitch"))
    }
    private fun invalidatePlan(){plan=null;if(::planText.isInitialized)planText.text="Analizo tekstin ose gjenero drejtpërdrejt."}
    private fun presetChoices():List<Preset> = if(referenceMix.isChecked)ReferenceProfiles.choices else Presets.all
    private fun makePlan():ScriptPlan {
        val selected=presetChoices().let{it[preset.selectedItemPosition.coerceIn(0,it.lastIndex)]}
        val p=ScriptDirector.analyse(script.text.toString(),language(),auto.isChecked,selected.id,Voices.list(language())[voice.selectedItemPosition.coerceIn(0,Voices.list(language()).lastIndex)].sid,layering.isChecked)
        val directed=if(referenceMix.isChecked)ReferenceProfiles.direct(p,auto.isChecked,selected.id=="cinematic_director")else p
        val effect=characterPicker.selected()
        return directed.copy(segments=directed.segments.map{it.copy(character=effect.profile,voicePackId=effect.pack?.id)})
    }
    private fun showPlan(){if(busy)return;try{plan=makePlan();displayPlan()}catch(e:Exception){status.text=e.message;Toast.makeText(this,e.message,Toast.LENGTH_LONG).show()}}
    private fun displayPlan(){plan?.let{planText.text="${it.segments.size} segmente  •  ${it.roles} role  •  ${it.voices} zëra  •  ${it.styles} miksime • ${it.layers} shtresa • ${it.segments.count{segment->segment.character!=CharacterVoice.NONE||segment.voicePackId!=null}} character FX"+(if(it.language==Language.SQ&&it.roles>1)"\nShqip: vetëm një zë model; shtresat janë DSP." else "")}}
    private fun editPlan(){if(busy)return;if(plan==null)showPlan();val current=plan?:return;val items=current.segments.mapIndexed{i,s->"${i+1}. ${s.role} · ${Voices.list(current.language).first{it.sid==s.sid}.name} · ${Presets.get(s.presetId).title} · ${s.voicePackId?.let{id->installedPacks.firstOrNull{it.id==id}?.title?:"Missing pack"}?:s.character.title}${if(s.layerSid!=null)" + layer" else ""}\n${s.text.take(95)}"};AlertDialog.Builder(this).setTitle("Segmentet (${items.size})").setItems(items.toTypedArray()){_,i->editSegment(i)}.setNegativeButton("Mbyll",null).show()}
    private fun editSegment(index:Int){val p=plan?:return;val seg=p.segments[index];val v=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(10),dp(20),dp(10));addView(text(seg.text,14,fg))};val voices=Voices.list(p.language);val vs=selector(voices.map{it.name});vs.setSelection(voices.indexOfFirst{it.sid==seg.sid});field(v,"Zëri",vs);val choices=presetChoices().filter{it.id!="cinematic_director"};val ps=selector(choices.map{it.title});ps.setSelection(choices.indexOfFirst{it.id==seg.presetId}.coerceAtLeast(0));field(v,"Miksimi",ps);val ls=selector(listOf("Pa shtresë")+voices.map{it.name});ls.setSelection(if(seg.layerSid==null)0 else voices.indexOfFirst{it.sid==seg.layerSid}+1);field(v,"Zëri dytësor",ls);val fx=addCharacterPicker(v,VoiceChoice(seg.character,installedPacks.firstOrNull{it.id==seg.voicePackId})){}
        AlertDialog.Builder(this).setTitle("Segmenti ${index+1}").setView(v).setPositiveButton("Ruaj"){_,_->val changed=p.segments.toMutableList();changed[index]=seg.copy(sid=voices[vs.selectedItemPosition].sid,presetId=choices[ps.selectedItemPosition].id,reason="manual override",layerSid=if(ls.selectedItemPosition==0)null else voices[ls.selectedItemPosition-1].sid,character=fx.selected().profile,voicePackId=fx.selected().pack?.id);plan=p.copy(segments=changed);displayPlan()}.setNegativeButton("Anulo",null).show()}
    private fun setBusy(value:Boolean){busy=value;listOf<View>(script,lang,voice,preset,characterPicker.category,characterPicker.voice,importPacks,libraryPacks,componentsButton,voiceOnly,referenceMix,auto,layering,analyse,gen,format,outro).forEach{it.isEnabled=!value};settings.values.forEach{it.isEnabled=!value};cancelBtn.visibility=if(value)View.VISIBLE else View.GONE;progress.visibility=if(value)View.VISIBLE else View.GONE;play.isEnabled=!value&&result!=null;save.isEnabled=!value&&result!=null}
    private fun startRender(){if(busy)return;val p=try{plan?:makePlan()}catch(e:Exception){status.text=e.message;return};plan=p;displayPlan();val mix=controls();val bitrate=kbps[format.selectedItemPosition];val end=outroSeconds[outro.selectedItemPosition];val useReference=referenceMix.isChecked;val dry=voiceOnly.isChecked;val fxStrength=settings.getValue("Character FX").progress/100.0
        if(!checkComponents(ModelStore.requirements(p,fxStrength,useReference,dry)))return
        stopPlayback();cancel=AtomicBoolean(false);val token=cancel;setBusy(true);progress.progress=0;status.text="Po përgatis…";getPreferences(MODE_PRIVATE).edit().putString("draft",script.text.toString()).apply()
        worker.execute{try{val r=RenderJob.generate(applicationContext,p,mix,bitrate,end,useReference,dry,fxStrength,token){percent,msg->runOnUiThread{if(!destroyed){progress.progress=percent;status.text=msg}}};runOnUiThread{if(!destroyed){result=r;setBusy(false);status.text="✓ MP3 i verifikuar · ${"%.1f".format(r.seconds)} s · ${r.voices} zëra";refreshLibrary()}}}catch(t:Throwable){runOnUiThread{if(!destroyed){setBusy(false);status.text=if(token.get())"Gjenerimi u anulua." else "Gabim: ${t.message?:t.javaClass.simpleName}"}}}}
    }
    private fun togglePlayback(){val f=result?.file?:return;if(player?.isPlaying==true){player?.pause();play.text="▶  Vazhdo";return};if(player!=null){player?.start();play.text="Ⅱ  Ndal";return};try{player=MediaPlayer().apply{setDataSource(f.path);setOnCompletionListener{stopPlayback()};setOnErrorListener{_,_,_->stopPlayback();status.text="Gabim gjatë dëgjimit";true};prepare();start()};play.text="Ⅱ  Ndal"}catch(e:Exception){stopPlayback();status.text=e.message}}
    private fun stopPlayback(){player?.release();player=null;if(::play.isInitialized)play.text="▶  Dëgjo"}
    private fun saveResult(){val file=result?.file?:return;if(busy)return;setBusy(true);cancelBtn.visibility=View.GONE;status.text="Po ruaj MP3…";worker.execute{var uri:android.net.Uri?=null;try{val values=ContentValues().apply{put(MediaStore.Audio.Media.DISPLAY_NAME,file.name);put(MediaStore.Audio.Media.MIME_TYPE,"audio/mpeg");put(MediaStore.Audio.Media.RELATIVE_PATH,"Music/HanziVoiceLab");put(MediaStore.Audio.Media.IS_PENDING,1)};uri=contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,values)?:error("Storage unavailable");contentResolver.openOutputStream(uri,"w").use{out->requireNotNull(out);file.inputStream().use{it.copyTo(out)}};contentResolver.update(uri,ContentValues().apply{put(MediaStore.Audio.Media.IS_PENDING,0)},null,null);runOnUiThread{if(!destroyed){setBusy(false);status.text="Ruajtur te Music/HanziVoiceLab"}}}catch(t:Throwable){uri?.let{contentResolver.delete(it,null,null)};runOnUiThread{if(!destroyed){setBusy(false);status.text="Ruajtja dështoi: ${t.message}"}}}}}
    private fun refreshLibrary(){exports.removeAllViews();val files=File(filesDir,"exports").listFiles()?.filter{it.isFile&&it.extension=="mp3"&&!it.name.startsWith('.') }?.sortedByDescending{it.lastModified()}?:emptyList();if(files.isEmpty())exports.addView(text("Nuk ka ende audio.",13,muted));files.take(25).forEach{f->exports.addView(button("♪  ${f.name}   ·   ${f.length()/1024} KB",false){if(!busy){stopPlayback();result=RenderResult(f,0.0,0,0,0);play.isEnabled=true;save.isEnabled=true;status.text="Zgjedhur: ${f.name}";togglePlayback()}})}}
    override fun onSaveInstanceState(outState:Bundle){super.onSaveInstanceState(outState);outState.putString("script",script.text.toString());outState.putInt("language",lang.selectedItemPosition);outState.putString("pendingComponent",pendingComponent)}
    override fun onDestroy(){downloadAccess=null;destroyed=true;cancel.set(true);stopPlayback();worker.shutdown();super.onDestroy()}
}
