using System;
using System.Collections.Generic;
using System.Linq;

namespace YouPlay
{
    /// <summary>One queue for YouTube Music (hidden page), SoundCloud (widget) and files (audio page).</summary>
    class Player
    {
        readonly Engine E;
        public List<Track> List = new List<Track>();
        public int I = -1; public string Name = "";
        public Track Cur;
        public bool Playing, Shuffle, Radio;
        public int Repeat;   // 0 off, 1 all, 2 one
        public double Time, Dur;
        public event Action TrackChanged, StateChanged;
        public Func<Track, bool> IsDisliked = t => false;
        DateTime scTick = DateTime.MinValue, lastPlay = DateTime.MinValue, ytHush = DateTime.MinValue;
        static readonly Random rnd = new Random();

        public Player(Engine e)
        {
            E = e;
            E.State += OnYtState;
            E.Ended += id => { if (Cur != null && Cur.Src == "yt" && id == Cur.VideoId) Next(true); };
            E.PlayerEvent += OnPage;
        }

        public void PlayList(List<Track> l, int at, string name)
        {
            if (l == null || l.Count == 0) return;
            var want = at >= 0 && at < l.Count ? l[at] : null;
            List = l.Where(t => t.Playable).Select(t => t.Copy()).ToList();
            if (List.Count == 0) return;
            int k = 0; if (want != null) for (int j = 0; j < List.Count; j++) if (List[j].Key == want.Key) { k = j; break; }
            Name = name ?? ""; Radio = false;
            if (Shuffle) { var first = List[k]; List.RemoveAt(k); List = List.OrderBy(x => rnd.Next()).ToList(); List.Insert(0, first); k = 0; }
            PlayAt(k);
        }
        public void AddNext(Track t) { if (Cur == null) { PlayList(new List<Track> { t }, 0, "Очередь"); return; } List.Insert(I + 1, t.Copy()); }
        public void PlayAt(int k)
        {
            if (k < 0 || k >= List.Count) return;
            var t = List[k];
            if (IsDisliked(t)) { if (k + 1 < List.Count) PlayAt(k + 1); return; }
            StopAll(t.Src);
            I = k; Cur = t; Time = 0; Dur = t.Duration; Playing = true; lastPlay = DateTime.Now;
            loading = t.Src == "yt"; kicks = 0;
            if (t.Src == "yt") { E.Control("expectEnd", "value", true); E.Eng("play", "videoId", t.VideoId); }
            else if (t.Src == "sc") E.ScLoad(t.Url);
            else E.PlayLocal(t.Id);
            if (TrackChanged != null) TrackChanged();
        }
        void StopAll(string except)
        {
            if (Cur == null) return;
            if (Cur.Src == "yt" && except != "yt") E.Control("pause");
            if (Cur.Src != "yt" && except == "yt") E.StopPage();
        }
        public void Next(bool auto)
        {
            if (Repeat == 2 && auto) { Seek(0); Resume(); return; }
            if (I + 1 < List.Count) PlayAt(I + 1);
            else if (Repeat == 1 && List.Count > 0) PlayAt(0);
            else if (Cur != null && Cur.Src == "yt" && Store.Bool("autoRadio", true)) { E.Control("expectEnd", "value", false); E.Control("next"); Radio = true; }
            else Pause();
        }
        public void Prev() { if (Time > 3) Seek(0); else if (I > 0) PlayAt(I - 1); else Seek(0); }
        public void Toggle() { if (Playing) Pause(); else Resume(); }
        // pause silences every source, so nothing can keep playing in the background
        public void Pause() { loading = false; E.Control("pause"); E.StopPage(); Playing = false; Changed(); }
        public void Resume() { if (Cur == null) return; if (Cur.Src == "yt") E.Control("play", "videoId", Cur.VideoId); else E.PlCmd(Cur.Src, "play", 0); Playing = true; Changed(); }
        public void Seek(double t) { if (Cur == null) return; Time = t; if (Cur.Src == "yt") E.Control("seek", "time", t); else E.PlCmd(Cur.Src, "seek", t); Changed(); }
        void Changed() { if (StateChanged != null) StateChanged(); }

        /// <summary>Called often by the window: keeps SoundCloud time moving between widget updates.</summary>
        public void Tick()
        {
            Kick();
            if (Cur != null && Cur.Src == "sc" && Playing) { var now = DateTime.Now; if (scTick != DateTime.MinValue) Time += (now - scTick).TotalSeconds; scTick = now; }
            else scTick = DateTime.MinValue;
        }

        // a YouTube track was asked for and has not started yet: reports about any other video are ignored meanwhile
        // (the previous one stopped at its end, or a half-switched page), so the screen never shows one track while another plays
        bool loading; int kicks;
        void Kick()
        {
            if (!loading || Cur == null || Cur.Src != "yt") return;
            double s = (DateTime.Now - lastPlay).TotalSeconds;
            if (s > 10 && kicks == 0 || s > 20 && kicks == 1) { kicks++; E.Eng("play", "videoId", Cur.VideoId); }
            else if (s > 35) { loading = false; Playing = false; Changed(); }
        }
        void OnYtState(Dictionary<string, object> s)
        {
            var vid = J.S(s, "videoId");
            bool sPlaying = J.B(s, "playing"), really = sPlaying && J.D(s, "time") > 0.5;
            if (Cur == null) { if (Radio && vid.Length > 0 && really) Adopt(s); else return; }
            if (Cur.Src != "yt") { if (sPlaying && (DateTime.Now - ytHush).TotalSeconds > 1) { ytHush = DateTime.Now; E.Control("pause"); } return; }   // a SoundCloud track or a file plays: YouTube Music stays quiet
            if (vid.Length > 0 && vid != Cur.VideoId)
            {
                if (loading || !really) return;
                // YouTube Music really moved on by itself (autoplay / repeat): follow what plays
                if (!Radio && (DateTime.Now - lastPlay).TotalSeconds < 6) return;
                int k = List.FindIndex(x => x.Src == "yt" && x.VideoId == vid);
                if (k >= 0) { I = k; Cur = List[k]; if (TrackChanged != null) TrackChanged(); }
                else if (!Radio && I + 1 < List.Count) { PlayAt(I + 1); return; }
                else if (J.S(s, "title").Length > 0) Adopt(s);
                else return;
            }
            if (really) loading = false;
            Playing = sPlaying || loading; Time = J.D(s, "time"); var d = J.D(s, "dur"); if (d > 0) Dur = d;
            bool filled = false;
            // the page reports title, artist and cover of exactly this video: a track taken over from YouTube Music's
            // own queue follows it, in case it was named before the page caught up
            string st = J.S(s, "title"), sa = Track.CleanArtist(J.S(s, "artist")), art = J.S(s, "art");
            bool fallbackArt = art.Contains("i.ytimg.com/vi/");   // the video's own picture: used only when there is nothing better
            // a track whose saved name belongs to another video (saved by older versions when tracks got mixed up):
            // the page knows the real title of the video that plays, so the track takes it over
            if (!Cur.Adopted && really && st.Length > 0 && Cur.Title.Length > 0 && !SameTitle(st, Cur.Title)) { Cur.Adopted = true; Cur.Title = ""; Cur.Art = ""; }
            if (Cur.Adopted && st.Length > 0 && st != Cur.Title) { Cur.Title = st; Cur.Artist = sa; if (art.Length > 0 && (!fallbackArt || Cur.Art.Length == 0)) Cur.Art = art; filled = true; }
            if (Cur.Adopted && art.Length > 0 && art != Cur.Art && (!fallbackArt || Cur.Art.Length == 0)) { Cur.Art = art; filled = true; }
            if (Cur.Art.Length == 0 && art.Length > 0) { Cur.Art = art; filled = true; }
            if (Cur.Title.Length == 0 && J.S(s, "title").Length > 0) { Cur.Title = J.S(s, "title"); if (Cur.Artist.Length == 0) Cur.Artist = Track.CleanArtist(J.S(s, "artist")); filled = true; }
            if (Cur.ArtistHref == null && J.S(s, "artistHref").Length > 0) Cur.ArtistHref = J.S(s, "artistHref");
            bool likeChanged = Cur.Liked != J.B(s, "liked") || Cur.Disliked != J.B(s, "disliked");
            Cur.Liked = J.B(s, "liked"); Cur.Disliked = J.B(s, "disliked");
            if ((likeChanged || filled) && TrackChanged != null) TrackChanged(); else Changed();
        }
        /// <summary>The same song name, ignoring case, punctuation and extras like "(Official Video)".</summary>
        public static bool SameTitle(string a, string b)
        {
            Func<string, string> n = x => System.Text.RegularExpressions.Regex.Replace((x ?? "").ToLowerInvariant(), @"[^\p{L}\p{N}]", "");
            string x1 = n(a), y1 = n(b);
            if (x1.Length == 0 || y1.Length == 0) return true;
            return x1.Contains(y1) || y1.Contains(x1);
        }
        void Adopt(Dictionary<string, object> s)
        {
            var t = new Track { Src = "yt", VideoId = J.S(s, "videoId"), Title = J.S(s, "title"), Artist = Track.CleanArtist(J.S(s, "artist")), Art = J.S(s, "art"), ArtistHref = J.S(s, "artistHref").Length > 0 ? J.S(s, "artistHref") : null, Adopted = true };
            List.Add(t); I = List.Count - 1; Cur = t;
            if (TrackChanged != null) TrackChanged();
        }
        void OnPage(Dictionary<string, object> ev)
        {
            if (Cur == null || Cur.Src != J.S(ev, "src")) return;
            var e = J.S(ev, "ev");
            if (e == "play") { Playing = true; Changed(); }
            else if (e == "pause") { Playing = false; Changed(); }
            else if (e == "progress") { Time = J.D(ev, "pos"); var d = J.D(ev, "dur"); if (d > 0) Dur = d; scTick = DateTime.Now; if (!Playing && Cur.Src == "sc") { Playing = true; Changed(); } }
            else if (e == "sound") { var d = J.D(ev, "dur"); if (d > 0) Dur = d; var a = J.S(ev, "art"); bool fill = false; if (Cur.Art.Length == 0 && a.Length > 0) { Cur.Art = a.Replace("-large.", "-t500x500."); fill = true; } if (Cur.Title.Length == 0 && J.S(ev, "title").Length > 0) { Cur.Title = J.S(ev, "title"); Cur.Artist = J.S(ev, "artist"); fill = true; } if (fill && TrackChanged != null) TrackChanged(); }
            else if (e == "finish") Next(true);
            else if (e == "error") System.Threading.Tasks.Task.Delay(500).ContinueWith(_ => System.Windows.Application.Current.Dispatcher.BeginInvoke((Action)(() => Next(true))));
        }
    }
}
