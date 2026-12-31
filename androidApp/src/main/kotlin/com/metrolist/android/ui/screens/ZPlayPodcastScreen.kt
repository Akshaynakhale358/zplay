package com.metrolist.android.ui.screens

import android.net.Uri
import android.util.Xml
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.util.concurrent.ConcurrentHashMap

private data class ZPodcast(val title:String,val author:String,val artwork:String,val feed:String,val count:Int)
private data class ZEpisode(val title:String,val audio:String,val date:String,val artwork:String)
private data class ZCache<T>(val time:Long,val value:T)
private object ZPodcastCache {
    private val popular=ConcurrentHashMap<String,ZCache<List<ZPodcast>>>()
    private val episodes=ConcurrentHashMap<String,ZCache<List<ZEpisode>>>()
    fun popular(key:String)=popular[key]?.takeIf{System.currentTimeMillis()-it.time<600_000}?.value
    fun savePopular(key:String,v:List<ZPodcast>){popular[key]=ZCache(System.currentTimeMillis(),v)}
    fun episodes(key:String)=episodes[key]?.takeIf{System.currentTimeMillis()-it.time<600_000}?.value
    fun saveEpisodes(key:String,v:List<ZEpisode>){episodes[key]=ZCache(System.currentTimeMillis(),v)}
}
private val zPodcastHttp by lazy { OkHttpClient.Builder().retryOnConnectionFailure(true).build() }
private fun zGet(url:String):String {
    val req=Request.Builder().url(url).header("User-Agent","ZPlay-Podcast/1.0").build()
    return zPodcastHttp.newCall(req).execute().use { r -> if(!r.isSuccessful) error("HTTP ${r.code}"); r.body.string() }
}
private fun zPopular(country:String):List<ZPodcast> {
    ZPodcastCache.popular(country)?.let{return it}
    val entries=JSONObject(zGet("https://itunes.apple.com/$country/rss/toppodcasts/limit=200/json"))
        .optJSONObject("feed")?.optJSONArray("entry") ?: return emptyList()
    val ids=(0 until entries.length()).mapNotNull{entries.optJSONObject(it)?.optJSONObject("id")?.optJSONObject("attributes")?.optString("im:id")?.takeIf(String::isNotBlank)}
    if(ids.isEmpty()) return emptyList()
    val rows=JSONObject(zGet("https://itunes.apple.com/lookup?id=${ids.joinToString(",")}&entity=podcast")).optJSONArray("results") ?: return emptyList()
    val found=(0 until rows.length()).mapNotNull { i ->
        val x=rows.optJSONObject(i) ?: return@mapNotNull null
        val feed=x.optString("feedUrl")
        if(feed.isBlank()) return@mapNotNull null
        ZPodcast(x.optString("collectionName","Podcast"),x.optString("artistName"),x.optString("artworkUrl600",x.optString("artworkUrl100")),feed,x.optInt("trackCount"))
    }
    ZPodcastCache.savePopular(country,found); return found
}
private fun zSearch(term:String):List<ZPodcast> {
    val rows=JSONObject(zGet("https://itunes.apple.com/search?media=podcast&entity=podcast&limit=100&term=${Uri.encode(term)}")).optJSONArray("results") ?: return emptyList()
    return (0 until rows.length()).mapNotNull { i ->
        val x=rows.optJSONObject(i) ?: return@mapNotNull null
        val feed=x.optString("feedUrl"); if(feed.isBlank()) return@mapNotNull null
        ZPodcast(x.optString("collectionName","Podcast"),x.optString("artistName"),x.optString("artworkUrl600",x.optString("artworkUrl100")),feed,x.optInt("trackCount"))
    }
}
private fun zEpisodes(feed:String):List<ZEpisode> {
    ZPodcastCache.episodes(feed)?.let{return it}
    val parser=Xml.newPullParser(); parser.setInput(zGet(feed).byteInputStream(),null)
    val out=mutableListOf<ZEpisode>(); var inside=false; var title=""; var audio=""; var date=""; var art=""
    while(parser.eventType!=XmlPullParser.END_DOCUMENT) {
        when(parser.eventType) {
            XmlPullParser.START_TAG -> when(parser.name.lowercase()) {
                "item"->{inside=true;title="";audio="";date="";art=""}
                "title"->if(inside&&title.isBlank()) title=parser.nextText().trim()
                "enclosure"->if(inside) audio=parser.getAttributeValue(null,"url") ?: ""
                "pubdate","published"->if(inside&&date.isBlank()) date=parser.nextText().trim()
                "image"->if(inside&&art.isBlank()) art=parser.getAttributeValue(null,"href") ?: ""
                "thumbnail"->if(inside&&art.isBlank()) art=parser.getAttributeValue(null,"url") ?: ""
            }
            XmlPullParser.END_TAG->if(parser.name.equals("item",true)&&inside){if(title.isNotBlank())out+=ZEpisode(title,audio,date,art);inside=false}
        }
        parser.next()
    }
    ZPodcastCache.saveEpisodes(feed,out); return out
}

@Composable
fun ZPlayPodcastScreen() {
    val player=LocalPlayerConnection.current
    val scope= rememberCoroutineScope()
    var search by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<ZPodcast?>(null) }
    val podcasts= remember { mutableStateListOf<ZPodcast>() }
    val episodes= remember { mutableStateListOf<ZEpisode>() }
    val storefronts= remember { listOf("in","us","gb","ca","au","sg","nz","ie","za","de","fr","jp","br","mx") }
    var nextCountry by remember { mutableIntStateOf(1) }
    var loadingMore by remember { mutableStateOf(false) }
    fun loadShow(show:ZPodcast) {
        selected=show; episodes.clear(); loading=true; error=null
        scope.launch { try { episodes.addAll(withContext(Dispatchers.IO){zEpisodes(show.feed)}) ; if(episodes.isEmpty()) error="Playable episodes सापडले नाहीत." }
            catch(e:Exception){error=e.message ?: "Podcast load झाला नाही."} finally{loading=false} }
    }
    LaunchedEffect(Unit) {
        loading=true
        try { podcasts.addAll(withContext(Dispatchers.IO){zPopular("in")}); if(podcasts.isEmpty())error="Popular Podcasts उपलब्ध नाहीत." }
        catch(e:Exception){error=e.message ?: "Podcasts load झाले नाहीत."} finally{loading=false}
    }
    Column(Modifier.fillMaxSize().padding(horizontal=16.dp, vertical=12.dp), verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween) {
            Text(if(selected==null) "Podcast" else selected!!.title, style=MaterialTheme.typography.headlineSmall)
            TextButton(onClick={if(selected!=null){selected=null;episodes.clear();error=null}else{searching=!searching;search="";error=null}}){Text(if(selected!=null)"Back" else "Search")}
        }
        if(selected==null) {
            if(searching) {
                OutlinedTextField(value=search,onValueChange={search=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Search podcasts")})
                Button(onClick={
                    if(search.isNotBlank()){loading=true;error=null;podcasts.clear()
                        scope.launch{try{podcasts.addAll(withContext(Dispatchers.IO){zSearch(search)});if(podcasts.isEmpty())error="Podcast सापडला नाही."}
                            catch(e:Exception){error=e.message ?: "Search failed"}finally{loading=false}}}
                },enabled=!loading){Text("Search")}
            }
            error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
            if(loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                items(podcasts){show->
                    Row(Modifier.fillMaxWidth().clickable{loadShow(show)}.padding(8.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        AsyncImage(model=show.artwork,contentDescription=show.title,modifier=Modifier.size(68.dp))
                        Column(Modifier.weight(1f)){Text(show.title,style=MaterialTheme.typography.titleMedium);Text(show.author,style=MaterialTheme.typography.bodySmall);Text("${show.count} episodes",style=MaterialTheme.typography.labelSmall)}
                    }
                }
                item { if(loadingMore) CircularProgressIndicator() }
                item {
                    if(nextCountry<storefronts.size) TextButton(onClick={
                        if(!loadingMore){loadingMore=true;scope.launch{try{val more=withContext(Dispatchers.IO){zPopular(storefronts[nextCountry])};val seen=podcasts.map{it.feed}.toSet();podcasts.addAll(more.filter{it.feed !in seen});nextCountry++}catch(_:Exception){}finally{loadingMore=false}}}
                    }){Text("Load more podcasts")}
                }
            }
        } else {
            Text(selected!!.author,style=MaterialTheme.typography.bodySmall)
            Text("All Episodes",style=MaterialTheme.typography.titleMedium)
            error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
            if(loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(verticalArrangement=Arrangement.spacedBy(6.dp)) {
                items(episodes){episode->
                    Row(Modifier.fillMaxWidth().padding(vertical=6.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        AsyncImage(model=episode.artwork.ifBlank{selected!!.artwork},contentDescription=null,modifier=Modifier.size(56.dp))
                        Column(Modifier.weight(1f)){Text(episode.title,maxLines=2);Text(episode.date,style=MaterialTheme.typography.labelSmall)}
                        Button(onClick={
                            val song=SongItem(id=episode.audio,title=episode.title,thumbnail=episode.artwork.ifBlank{selected!!.artwork},artists=listOf(ArtistTiny(null,selected!!.author)),album=null,podcastId=selected!!.feed)
                            player?.playSong(song,"")
                        },enabled=episode.audio.isNotBlank()&&player!=null){Text("Play")}
                    }
                }
            }
        }
    }
}
