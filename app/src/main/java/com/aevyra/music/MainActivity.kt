package com.aevyra.music

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.common.C
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MainActivity : ComponentActivity() {
    private lateinit var library: Library
    private var controller by mutableStateOf<MediaController?>(null)
    private var future: ListenableFuture<MediaController>? = null
    private var songs by mutableStateOf<List<Song>>(emptyList())
    private var root by mutableStateOf("")
    private var canRead by mutableStateOf(false)
    private var refresh by mutableIntStateOf(0)
    private var message by mutableStateOf("")
    private val audioPermission get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        canRead = ContextCompat.checkSelfPermission(this,audioPermission) == PackageManager.PERMISSION_GRANTED; refresh++
    }
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runCatching {
            contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            root = uri.toString(); library.prefs.edit().putString("root",root).apply(); refresh++
        }.onFailure { message = "No se pudo guardar el permiso: ${it.message}" }
    }
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(selfChange: Boolean) { refresh++ } }
    private fun requestAudio() {
        val requested = mutableListOf(audioPermission)
        if (Build.VERSION.SDK_INT >= 33) requested += Manifest.permission.POST_NOTIFICATIONS
        permissions.launch(requested.toTypedArray())
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        library = Library(this); root = library.prefs.getString("root","").orEmpty()
        canRead = ContextCompat.checkSelfPermission(this,audioPermission) == PackageManager.PERMISSION_GRANTED
        runCatching { contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,true,observer) }
        setContent { MusicScreen() }
    }
    override fun onStart() {
        super.onStart(); canRead = ContextCompat.checkSelfPermission(this,audioPermission) == PackageManager.PERMISSION_GRANTED; refresh++
        val f = MediaController.Builder(this,SessionToken(this,ComponentName(this,PlaybackService::class.java))).buildAsync()
        future = f
        f.addListener({ if (future === f) runCatching { controller = f.get() }.onFailure { message = "Error al conectar el reproductor" } },ContextCompat.getMainExecutor(this))
    }
    override fun onStop() { future?.let { MediaController.releaseFuture(it) }; future = null; controller = null; super.onStop() }
    override fun onDestroy() { runCatching { contentResolver.unregisterContentObserver(observer) }; super.onDestroy() }

    @Composable private fun MusicScreen() {
        val prefs = library.prefs
        val scope = rememberCoroutineScope()
        var accent by remember { mutableStateOf(prefs.getInt("accent",0)) }
        var mode by remember { mutableStateOf("Canciones") }
        var search by remember { mutableStateOf("") }
        var folder by remember { mutableStateOf<String?>(null) }
        var path by remember(root) { mutableStateOf<List<String>>(emptyList()) }
        var treeSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
        var remembered by remember { mutableStateOf(library.rememberedSongs()) }
        var dirs by remember { mutableStateOf<List<String>>(emptyList()) }
        var favorites by remember { mutableStateOf(library.favorites()) }
        var playlists by remember { mutableStateOf(library.playlists()) }
        var chosenList by remember { mutableStateOf<String?>(null) }
        var dialog by remember { mutableStateOf("") }
        var text by remember { mutableStateOf("") }
        var chosenSong by remember { mutableStateOf<Song?>(null) }
        var showClock by remember { mutableStateOf(prefs.getBoolean("show_clock",true)) }
        var clock by remember { mutableIntStateOf(prefs.getInt("clock_minutes",0)) }
        var clockVolume by remember { mutableFloatStateOf(prefs.getFloat("clock_volume",0.8f)) }
        var deadline by remember { mutableLongStateOf(prefs.getLong("sleep_deadline",0)) }
        var showTimer by remember { mutableStateOf(prefs.getBoolean("show_timer",true)) }
        var tick by remember { mutableIntStateOf(0) }
        var err by remember { mutableStateOf("") }
        val p = controller
        LaunchedEffect(canRead,refresh) {
            if (canRead) {
                val result = withContext(Dispatchers.IO) { runCatching { library.scan() } }
                songs = result.getOrDefault(emptyList()); result.exceptionOrNull()?.let { err = "No se pudo leer la biblioteca: ${it.message}" }
            } else songs = emptyList()
        }
        LaunchedEffect(root,path,refresh) {
            if (root.isBlank()) { dirs = emptyList(); treeSongs = emptyList() }
            else {
                val result = withContext(Dispatchers.IO) { runCatching { library.folderEntries(root,path) } }
                val entries = result.getOrNull(); dirs = entries?.first.orEmpty(); treeSongs = entries?.second.orEmpty()
                if (entries != null) { remembered = withContext(Dispatchers.IO) { library.rememberSongs(entries.second); library.rememberedSongs() } }
                result.exceptionOrNull()?.let { err = "No se pudo abrir la carpeta: ${it.message}" }
            }
        }
        LaunchedEffect(p) {
            while (true) { tick++; deadline = prefs.getLong("sleep_deadline",0); delay(500) }
        }
        DisposableEffect(p) {
            val listener = object: Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) { tick++ }
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) { err = "No se pudo reproducir: ${error.errorCodeName}" }
            }
            p?.addListener(listener); onDispose { p?.removeListener(listener) }
        }
        val all = (songs + treeSongs + remembered).distinctBy { it.uri }
        val selected = when(mode) {
            "Favoritos" -> all.filter { it.uri in favorites }
            "Carpetas" -> if (folder == null) emptyList() else songs.filter { it.folder == folder }
            "Archivos" -> treeSongs
            "Listas" -> chosenList?.let { playlists[it].orEmpty().mapNotNull { uri -> all.find { it.uri == uri } } }.orEmpty()
            else -> songs
        }.filter { song -> listOf(song.title,song.artist,song.album,song.folder).any { it.contains(search,ignoreCase=true) } }
        fun play(list: List<Song>, index: Int) { if (p == null) { err = "El reproductor aún no está conectado"; return }; if (list.isNotEmpty()) { p.setMediaItems(list.map { it.item() },index,0); p.prepare(); p.play() } }
        fun favorite(song: Song) { favorites = if(song.uri in favorites) favorites - song.uri else favorites + song.uri; library.saveFavorites(favorites) }
        val primary = listOf(Color(0xFFF1A5BD),Color(0xFFD2B4FF),Color(0xFF91DEDA),Color(0xFFFFCF90))[accent.coerceIn(0,3)]
        MaterialTheme(colorScheme=darkColorScheme(primary=primary,onPrimary=Color(0xFF1D101A),background=Color(0xFF100D13),surface=Color(0xFF1C1622),surfaceVariant=Color(0xFF2E2233),secondary=Color(0xFFD2B4FF))) {
            Scaffold(containerColor=MaterialTheme.colorScheme.background, contentWindowInsets=WindowInsets.safeDrawing) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).padding(horizontal=14.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("AEVYRA",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Black,color=primary)
                            Text("MUSIC  /  Biblioteca local",style=MaterialTheme.typography.labelMedium)
                        }
                        TextButton(onClick={dialog="settings"}) { Text("Ajustes") }
                    }
                    if (!canRead) Button(onClick={requestAudio()},modifier=Modifier.fillMaxWidth()) { Text("Permitir acceso a música") }
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        for (name in listOf("Canciones","Carpetas","Archivos","Favoritos","Listas","Cola")) FilterChip(selected=mode==name,onClick={mode=name; search=""; folder=null; chosenList=null},label={Text(name)})
                    }
                    if (mode != "Cola") OutlinedTextField(value=search,onValueChange={search=it},placeholder={Text("Buscar canciones, artistas o álbumes")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    if (err.isNotBlank() || message.isNotBlank()) { Row(verticalAlignment=Alignment.CenterVertically) { Text(err.ifBlank { message },Modifier.weight(1f),color=primary); TextButton(onClick={err="";message=""}) {Text("Cerrar")} } }
                    if (mode=="Archivos") {
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) { Text(if(root.isBlank()) "Selecciona una carpeta" else "/"+path.joinToString("/"),Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis); TextButton(onClick={picker.launch(null)}) {Text("Elegir")} }
                        if(root.isNotBlank()) Row { if(path.isNotEmpty()) TextButton(onClick={path=path.dropLast(1)}) {Text("Subir")}; TextButton(onClick={text="";dialog="folder"}) {Text("+ Carpeta")}; TextButton(onClick={refresh++}) {Text("Actualizar")} }
                    }
                    if(mode=="Carpetas" && folder!=null) TextButton(onClick={folder=null}) {Text("‹ Todas las carpetas")}
                    if(mode=="Listas") Row { TextButton(onClick={text="";dialog="playlist"}) {Text("+ Lista")}; if(chosenList!=null) TextButton(onClick={chosenList=null}) {Text("‹ Todas las listas")} }
                    val observedTick = tick
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        if(mode=="Cola") {
                            val count = observedTick.let { p?.mediaItemCount ?: 0 }
                            if(count==0) item { Text("La cola está vacía") }
                            items(count) { i ->
                                val item = p?.getMediaItemAt(i)
                                Row(Modifier.fillMaxWidth().padding(vertical=3.dp),verticalAlignment=Alignment.CenterVertically) {
                                    Text(item?.mediaMetadata?.title?.toString().orEmpty(),Modifier.weight(1f).clickable { p?.seekToDefaultPosition(i); p?.play() },maxLines=2,color=if(p?.currentMediaItemIndex==i) primary else MaterialTheme.colorScheme.onSurface)
                                    if(i>0) TextButton(onClick={p?.moveMediaItem(i,i-1)}) {Text("↑")}
                                    if(i<count-1) TextButton(onClick={p?.moveMediaItem(i,i+1)}) {Text("↓")}
                                    TextButton(onClick={p?.removeMediaItem(i)}) {Text("×")}
                                }
                            }
                        } else if(mode=="Carpetas" && folder==null) {
                            val groups=songs.groupBy{it.folder}.toSortedMap(); items(groups.keys.filter{it.contains(search,true)}.toList().size) { i -> val name=groups.keys.filter{it.contains(search,true)}.toList()[i]; ListItem(headlineContent={Text(name.ifBlank { "Sin carpeta" })},supportingContent={Text("${groups[name]?.size} canciones")},modifier=Modifier.clickable {folder=name;search=""}) }
                        } else if(mode=="Listas" && chosenList==null) {
                            val names=playlists.keys.filter{it.contains(search,true)}.sorted(); items(names.size) {i -> val name=names[i]; ListItem(headlineContent={Text(name)},supportingContent={Text("${playlists[name]?.size} canciones")},modifier=Modifier.clickable{chosenList=name;search=""}) }
                        } else {
                            if(mode=="Archivos") items(dirs.filter{it.contains(search,true)}.size) {i -> val name=dirs.filter{it.contains(search,true)}[i]; ListItem(headlineContent={Text("▸  $name")},modifier=Modifier.clickable{path=path+name;search=""}) }
                            if(selected.isEmpty() && (mode!="Archivos" || dirs.isEmpty())) item { Text("No hay canciones en esta vista",Modifier.padding(12.dp),color=MaterialTheme.colorScheme.onSurfaceVariant) }
                            itemsIndexed(selected,key={_,s->s.uri}) { i,s ->
                                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface,MaterialTheme.shapes.medium).padding(8.dp),verticalAlignment=Alignment.CenterVertically) {
                                    Text("♫",color=primary,style=MaterialTheme.typography.headlineSmall,modifier=Modifier.padding(end=10.dp))
                                    Column(Modifier.weight(1f).clickable{play(selected,i)}) {Text(s.title,maxLines=2,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.Medium); Text(s.artist.ifBlank { s.folder.ifBlank { "Audio local" } },style=MaterialTheme.typography.bodySmall,maxLines=1,overflow=TextOverflow.Ellipsis)}
                                    TextButton(onClick={favorite(s)}) {Text(if(s.uri in favorites) "♥" else "♡")}
                                    TextButton(onClick={chosenSong=s;dialog="song"}) {Text("⋮")}
                                }
                            }
                        }
                    }
                    // Reading observedTick makes progress and controller state recompose.
                    key(p) { PlayerPanel(p,observedTick,primary) }
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        if(showTimer) AssistChip(onClick={dialog="timer"},label={Text(if(deadline>SystemClock.elapsedRealtime()) "Dormir: ${remainingMinutes(deadline,SystemClock.elapsedRealtime())} min" else "Dormir")})
                        if(showClock) AssistChip(onClick={dialog="clock"},label={Text(if(clock>0) "Reloj: $clock min" else "Reloj parlante")})
                    }
                }
            }
            if(dialog.isNotBlank()) AlertDialog(onDismissRequest={dialog=""},title={Text(when(dialog){"folder"->"Crear carpeta real";"playlist"->"Nueva lista";"song"->chosenSong?.title.orEmpty();"settings"->"Personalización";"clock"->"Reloj parlante";"timer"->"Temporizador";else->"Opciones"})},text={
                Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    when(dialog){
                        "folder","playlist" -> OutlinedTextField(value=text,onValueChange={text=it},label={Text("Nombre")},singleLine=true)
                        "song" -> { TextButton(enabled=p!=null,onClick={chosenSong?.let{p?.addMediaItem(it.item())};dialog=""}){Text("Añadir al final de la cola")}; Text("Añadir a lista:"); if(playlists.isEmpty()) Text("Primero crea una lista en la pestaña Listas."); playlists.keys.sorted().forEach { name -> TextButton(onClick={chosenSong?.let { song -> playlists=playlists+(name to (playlists[name].orEmpty()+song.uri).distinct());library.savePlaylists(playlists)};dialog=""}){Text(name)} }; if(mode=="Listas"&&chosenList!=null) TextButton(onClick={ val name=chosenList.orEmpty(); playlists=playlists+(name to playlists[name].orEmpty().filterNot{it==chosenSong?.uri});library.savePlaylists(playlists);dialog=""}){Text("Quitar de esta lista")} }
                        "settings" -> {Text("Color de acento"); Row(Modifier.horizontalScroll(rememberScrollState())) {listOf("Vino","Morado","Menta","Oro").forEachIndexed{i,n->TextButton(onClick={accent=i;prefs.edit().putInt("accent",i).apply()}){Text(n)}}}; Row(verticalAlignment=Alignment.CenterVertically){Text("Mostrar reloj",Modifier.weight(1f)); Switch(checked=showClock,onCheckedChange={showClock=it;prefs.edit().putBoolean("show_clock",it).apply()})}; Row(verticalAlignment=Alignment.CenterVertically){Text("Mostrar temporizador",Modifier.weight(1f));Switch(checked=showTimer,onCheckedChange={showTimer=it;prefs.edit().putBoolean("show_timer",it).apply()})};TextButton(onClick={accent=0;showClock=true;showTimer=true;prefs.edit().putInt("accent",0).putBoolean("show_clock",true).putBoolean("show_timer",true).apply()}){Text("Restaurar apariencia")};TextButton(onClick={refresh++;dialog=""}){Text("Actualizar biblioteca")} }
                        "clock" -> {Text(if(prefs.getBoolean("clock_voice_ready",false)) "Voz española sin conexión disponible" else "Necesitas instalar una voz española sin conexión en los ajustes de Android."); Text("Anunciar cada:"); listOf(0,1,5,15,30,60).chunked(3).forEach{values->Row{values.forEach{n->FilterChip(selected=clock==n,onClick={clock=n;prefs.edit().putInt("clock_minutes",n).apply()},label={Text(if(n==0)"No" else "$n min")},modifier=Modifier.padding(end=4.dp))}}};Text("Volumen de voz");Slider(value=clockVolume,onValueChange={clockVolume=it;prefs.edit().putFloat("clock_volume",it).apply()}) }
                        "timer" -> {Text("Pausar la música después de:"); listOf(5,15,30,45,60,90).chunked(3).forEach{values->Row{values.forEach{n->TextButton(onClick={deadline=SystemClock.elapsedRealtime()+n*60_000L;prefs.edit().putLong("sleep_deadline",deadline).apply();dialog=""}){Text("$n min")}}}};TextButton(onClick={deadline=0;prefs.edit().remove("sleep_deadline").apply();dialog=""}){Text("Cancelar temporizador")} }
                    }
                }
            },confirmButton={TextButton(onClick={
                val action=dialog; val name=text.trim(); dialog=""
                if(action=="folder") scope.launch { val result=withContext(Dispatchers.IO){runCatching{library.createFolder(root,path,name)}};result.onSuccess{refresh++}.onFailure{err=it.message?:"No se pudo crear la carpeta"} }
                if(action=="playlist") {if(name.isBlank()||name in playlists) err="Nombre vacío o repetido" else {playlists=playlists+(name to emptyList());library.savePlaylists(playlists);chosenList=name}}
            }){Text(if(dialog in listOf("folder","playlist"))"Crear" else "Cerrar")}},dismissButton={if(dialog in listOf("folder","playlist")) TextButton(onClick={dialog=""}){Text("Cancelar")}})
        }
    }
}

@Composable private fun PlayerPanel(p: MediaController?, tick: Int, accent: Color) {
    val position = tick.let { p?.currentPosition ?: 0L }.coerceAtLeast(0)
    val duration = (p?.duration ?: 0L).let{if(it==C.TIME_UNSET||it<0)0L else it}
    var drag by remember { mutableStateOf<Float?>(null) }
    val enabled = p != null && p.mediaItemCount>0
    Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(p?.mediaMetadata?.title?.toString()?.takeIf{it.isNotBlank()}?:"Selecciona una canción",maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.Bold,color=accent)
            Text(p?.mediaMetadata?.artist?.toString().orEmpty(),style=MaterialTheme.typography.bodySmall,maxLines=1)
            Slider(value=drag?:if(duration>0)(position.toDouble()/duration).toFloat().coerceIn(0f,1f) else 0f,onValueChange={drag=it},onValueChangeFinished={drag?.let{p?.seekTo((it*duration).toLong())};drag=null},enabled=enabled&&duration>0)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(time(position),style=MaterialTheme.typography.labelSmall);Text(time(duration),style=MaterialTheme.typography.labelSmall)}
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
                TextButton(onClick={p?.seekToPrevious()},enabled=enabled){Text("Anterior")}
                Button(onClick={if(p?.playWhenReady==true)p.pause() else p?.play()},enabled=enabled){Text(if(p?.playWhenReady==true)"Pausa" else "Reproducir")}
                TextButton(onClick={p?.seekToNext()},enabled=enabled){Text("Siguiente")}
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                FilterChip(selected=p?.shuffleModeEnabled==true,onClick={p?.let{it.shuffleModeEnabled=!it.shuffleModeEnabled}},enabled=enabled,label={Text("Aleatorio")})
                val repeat=p?.repeatMode?:0
                FilterChip(selected=repeat!=0,onClick={p?.repeatMode=(repeat+1)%3},enabled=enabled,label={Text(when(repeat){Player.REPEAT_MODE_ONE->"Repetir 1";Player.REPEAT_MODE_ALL->"Repetir cola";else->"Sin repetir"})})
                val speed=p?.playbackParameters?.speed?:1f
                AssistChip(onClick={p?.setPlaybackSpeed(nextSpeed(speed))},enabled=enabled,label={Text("${speed}×")})
            }
        }
    }
}
private fun time(ms: Long): String = formatTime(ms)
