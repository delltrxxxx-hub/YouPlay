using System;
using System.Collections.Generic;
using System.IO;
using System.IO.Pipes;
using System.Linq;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;

namespace YouPlay
{
    /// <summary>
    /// Track links that only YouPlay opens: youplay://t/&lt;code&gt;.
    /// The code is the track packed and scrambled with a random salt, so every link looks different
    /// and a browser or another app sees only noise. YouPlay on any PC unpacks it and plays the track.
    /// </summary>
    static class ShareLink
    {
        public const string Scheme = "youplay";
        static readonly byte[] Key = Encoding.ASCII.GetBytes("YouPlay·share·v1·k7Q2mZ");
        static readonly Random rnd = new Random();
        static readonly Regex VideoId = new Regex(@"^[A-Za-z0-9_-]{11}$");
        static readonly Regex ScUrl = new Regex(@"^https://(on\.|m\.)?soundcloud\.com/[^\s|]+$", RegexOptions.IgnoreCase);
        static readonly Regex Find = new Regex(@"youplay://t/([A-Za-z0-9_-]{8,})", RegexOptions.IgnoreCase);

        public static bool CanShare(Track t) { return t != null && ((t.Src == "yt" && !string.IsNullOrEmpty(t.VideoId)) || (t.Src == "sc" && !string.IsNullOrEmpty(t.Url))); }

        static byte[] KeyStream(byte[] salt, int n)
        {
            // keystream: SHA-256 over key + salt + block counter
            var o = new byte[n];
            using (var sha = System.Security.Cryptography.SHA256.Create())
                for (int blk = 0, p = 0; p < n; blk++)
                {
                    var h = sha.ComputeHash(Key.Concat(salt).Concat(BitConverter.GetBytes(blk)).ToArray());
                    for (int k = 0; k < h.Length && p < n; k++) o[p++] = h[k];
                }
            return o;
        }
        static string B64(byte[] b) { return Convert.ToBase64String(b).TrimEnd('=').Replace('+', '-').Replace('/', '_'); }
        static byte[] UnB64(string s) { s = s.Replace('-', '+').Replace('_', '/'); while (s.Length % 4 != 0) s += "="; return Convert.FromBase64String(s); }
        static string Cut(string s, int n) { s = (s ?? "").Replace("|", "/").Replace("\n", " ").Trim(); return s.Length > n ? s.Substring(0, n) : s; }

        /// <summary>A fresh link for the track (a new random salt every time).</summary>
        public static string Make(Track t)
        {
            var id = t.Src == "yt" ? t.VideoId : t.Url;
            var plain = Encoding.UTF8.GetBytes("1|" + t.Src + "|" + id + "|" + Cut(t.Title, 80) + "|" + Cut(t.Artist, 60));
            byte[] packed;
            using (var ms = new MemoryStream())
            {
                using (var z = new System.IO.Compression.DeflateStream(ms, System.IO.Compression.CompressionLevel.Optimal, true)) z.Write(plain, 0, plain.Length);
                packed = ms.ToArray();
            }
            var salt = new byte[3]; lock (rnd) rnd.NextBytes(salt);
            var ks = KeyStream(salt, packed.Length + 2);
            var body = new byte[packed.Length + 2];
            int sum = 0; foreach (var b in plain) sum = (sum * 31 + b) & 0xFFFF;
            body[0] = (byte)(sum >> 8); body[1] = (byte)sum;
            Array.Copy(packed, 0, body, 2, packed.Length);
            for (int i = 0; i < body.Length; i++) body[i] ^= ks[i];
            return Scheme + "://t/" + B64(salt.Concat(body).ToArray());
        }

        /// <summary>Finds a YouPlay link in any text and unpacks it; null if there is none or it is damaged.</summary>
        public static Track Read(string text)
        {
            if (string.IsNullOrEmpty(text)) return null;
            var m = Find.Match(text);
            if (!m.Success) return null;
            try
            {
                var all = UnB64(m.Groups[1].Value);
                if (all.Length < 8) return null;
                var salt = all.Take(3).ToArray(); var body = all.Skip(3).ToArray();
                var ks = KeyStream(salt, body.Length);
                for (int i = 0; i < body.Length; i++) body[i] ^= ks[i];
                byte[] plain;
                using (var src = new MemoryStream(body, 2, body.Length - 2))
                using (var z = new System.IO.Compression.DeflateStream(src, System.IO.Compression.CompressionMode.Decompress))
                using (var outp = new MemoryStream()) { var buf = new byte[4096]; int n; while ((n = z.Read(buf, 0, buf.Length)) > 0) { outp.Write(buf, 0, n); if (outp.Length > 4096) return null; } plain = outp.ToArray(); }
                int sum = 0; foreach (var b in plain) sum = (sum * 31 + b) & 0xFFFF;
                if (body[0] != (byte)(sum >> 8) || body[1] != (byte)sum) return null;
                var f = Encoding.UTF8.GetString(plain).Split('|');
                if (f.Length < 5 || f[0] != "1") return null;
                var t = new Track { Src = f[1], Title = f[3], Artist = f[4] };
                if (t.Src == "yt" && VideoId.IsMatch(f[2])) t.VideoId = f[2];
                else if (t.Src == "sc" && ScUrl.IsMatch(f[2])) t.Url = f[2];
                else return null;
                return t;
            }
            catch { return null; }
        }

        /// <summary>Makes Windows open youplay:// links with this YouPlay (per user, no admin rights).</summary>
        public static void Register()
        {
            try
            {
                var exe = Path.Combine(Program.Dir, "YouPlay.exe");
                if (!File.Exists(exe)) return;
                using (var k = Microsoft.Win32.Registry.CurrentUser.CreateSubKey(@"Software\Classes\" + Scheme))
                {
                    k.SetValue("", "URL:YouPlay"); k.SetValue("URL Protocol", "");
                    using (var ic = k.CreateSubKey("DefaultIcon")) ic.SetValue("", "\"" + exe + "\",0");
                    using (var c = k.CreateSubKey(@"shell\open\command")) c.SetValue("", "\"" + exe + "\" \"%1\"");
                }
            }
            catch { }
        }

        // ── a link clicked while YouPlay already runs reaches the open window through a named pipe ──
        static string PipeName { get { return "YouPlay.Link." + Program.Data.GetHashCode().ToString("x"); } }
        public static bool SendToRunning(string link)
        {
            try
            {
                using (var c = new NamedPipeClientStream(".", PipeName, PipeDirection.Out))
                {
                    c.Connect(1500);
                    var b = Encoding.UTF8.GetBytes(link);
                    c.Write(b, 0, b.Length); c.Flush();
                }
                return true;
            }
            catch { return false; }
        }
        public static void Listen(Action<string> onLink)
        {
            Task.Run(() =>
            {
                while (true)
                {
                    try
                    {
                        using (var s = new NamedPipeServerStream(PipeName, PipeDirection.In, 1))
                        {
                            s.WaitForConnection();
                            using (var r = new StreamReader(s, Encoding.UTF8)) { var text = r.ReadToEnd(); if (text.Length > 0 && text.Length < 8192) onLink(text); }
                        }
                    }
                    catch { System.Threading.Thread.Sleep(1000); }
                }
            });
        }
    }

    partial class MainWindow
    {
        public string PendingLink;

        /// <summary>The share card: a fresh YouPlay-only link, copy button, a new link on request.</summary>
        void ShareTrack(Track t)
        {
            if (!ShareLink.CanShare(t)) { Toast(t != null && t.Src == "local" ? "Файлом с компьютера поделиться нельзя" : "Этим треком нельзя поделиться"); return; }
            var sp = new StackPanel();
            sp.Children.Add(DialogTitle("Поделиться треком"));
            sp.Children.Add(TrackHead(t));
            var box = new TextBox
            {
                Text = ShareLink.Make(t), IsReadOnly = true, FontSize = 13, FontFamily = new FontFamily("Consolas, Cascadia Mono, Segoe UI"),
                Foreground = Ui.Br(Ui.TEXT), Background = Ui.Br(Ui.S2), BorderThickness = new Thickness(0), Padding = new Thickness(12, 10, 12, 10),
                TextWrapping = TextWrapping.Wrap, CaretBrush = Ui.Br(Ui.TEXT), Margin = new Thickness(0, 2, 0, 0)
            };
            sp.Children.Add(new Border { CornerRadius = Ui.CR(12), Background = Ui.Br(Ui.S2), Child = box, ClipToBounds = true });
            var note = Ui.Wrap("Эта ссылка открывается только в YouPlay: другу нужно кликнуть по ней или скопировать её и нажать Ctrl+V в YouPlay. Браузер и другие приложения её не поймут. Каждый раз получается новая ссылка — все они работают.", 12.5, Ui.MUTED);
            note.Margin = new Thickness(2, 12, 2, 0); sp.Children.Add(note);
            var btns = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Right, Margin = new Thickness(0, 18, 0, 0) };
            var again = Ui.Pill("Новая ссылка", false, () => { box.Text = ShareLink.Make(t); }, "update"); again.Margin = new Thickness(0, 0, 10, 0); btns.Children.Add(again);
            btns.Children.Add(Ui.Pill("Скопировать", true, () =>
            {
                try { Clipboard.SetText(box.Text); } catch { try { System.Threading.Thread.Sleep(80); Clipboard.SetText(box.Text); } catch { Toast("Не удалось скопировать — выделите ссылку и нажмите Ctrl+C"); return; } }
                CloseDialog(); Toast("Ссылка скопирована — отправьте её другу");
            }, "link"));
            sp.Children.Add(btns);
            OpenDialog(sp, 520);
        }

        /// <summary>Plays the track from a YouPlay link (clicked, pasted or typed into search).</summary>
        bool OpenLink(string text, bool quiet = false)
        {
            var t = ShareLink.Read(text);
            if (t == null) { if (!quiet) Toast("Ссылка YouPlay повреждена или неполная"); return false; }
            if (!E.Ready) { PendingLink = text; Toast("Открою трек, как только YouTube Music будет готов…"); return true; }
            PendingLink = null;
            if (WindowState == WindowState.Minimized) WindowState = WindowState.Normal;
            Activate();
            CloseDialog();
            PlayList(new List<Track> { t }, 0, "Вам прислали трек");
            Toast("▶ " + (t.Title.Length > 0 ? t.Title : "Трек") + (t.Artist.Length > 0 ? " — " + t.Artist : ""));
            return true;
        }
        public void OpenLinkFromOutside(string text) { OpenLink(text); }
        void TryPendingLink() { if (PendingLink != null && E.Ready) OpenLink(PendingLink); }
        /// <summary>Ctrl+V anywhere outside a text field: opens a YouPlay link from the clipboard.</summary>
        bool PasteLink()
        {
            string s = null;
            try { if (Clipboard.ContainsText()) s = Clipboard.GetText(); } catch { }
            if (s == null || ShareLink.Read(s) == null) return false;
            return OpenLink(s);
        }
    }
}
