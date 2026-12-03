using System;
using System.Collections.Generic;
using System.Linq;
using System.Text.RegularExpressions;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Documents;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Effects;

namespace YouPlay
{
    partial class MainWindow
    {
        // ═════════ player bar ═════════
        Border bar, barArt, bPlay, bLike, bShuffle, bRepeat; TextBlock bTitle, bArtist, bCur, bDur; SeekBar bSeek; Slider vol;
        FrameworkElement BuildPlayerBar()
        {
            var g = new Grid { Height = 88, Margin = new Thickness(18, 0, 18, 0) };
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star), MinWidth = 220 });
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1.5, GridUnitType.Star), MinWidth = 340 });
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star), MinWidth = 220 });
            // left: track
            var left = new Grid { VerticalAlignment = VerticalAlignment.Center };
            left.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto }); left.ColumnDefinitions.Add(new ColumnDefinition()); left.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            barArt = Ui.Cover(null, 56, 56, 10, "music"); left.Children.Add(barArt);
            var meta = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(14, 0, 10, 0) };
            bTitle = Ui.Text("", 14.5, Ui.TEXT, true); bArtist = Ui.Text("", 12.5, Ui.MUTED); bArtist.Margin = new Thickness(0, 4, 0, 0); bArtist.Cursor = Cursors.Hand;
            bArtist.MouseLeftButtonUp += (s, e) => { if (P.Cur != null) { OpenArtistFor(P.Cur); e.Handled = true; } };
            bArtist.MouseEnter += (s, e) => bArtist.TextDecorations = TextDecorations.Underline; bArtist.MouseLeave += (s, e) => bArtist.TextDecorations = null;
            meta.Children.Add(bTitle); meta.Children.Add(bArtist); Grid.SetColumn(meta, 1); left.Children.Add(meta);
            bLike = Ui.IconButton("heartLine", 36, 19, Ui.TEXT, Colors.Transparent, Like, "Нравится"); Grid.SetColumn(bLike, 2); left.Children.Add(bLike);
            var leftHit = new Border { Child = left, Background = Brushes.Transparent, Cursor = Cursors.Hand };
            leftHit.MouseLeftButtonUp += (s, e) => { if (!(e.OriginalSource is FrameworkElement) || !IsInside(e.OriginalSource as DependencyObject, bLike)) OpenNP(); };
            g.Children.Add(leftHit);
            // center: controls + seek
            var center = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(10, 0, 10, 0) };
            var ctl = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center };
            bShuffle = Ui.IconButton("shuffle", 34, 18, Ui.MUTED, Colors.Transparent, ToggleShuffle, "Перемешать");
            bPlay = Ui.IconButton("play", 40, 20, Ui.OnFill, Ui.Fill, () => P.Toggle(), "Пауза / играть");
            bRepeat = Ui.IconButton("repeat", 34, 18, Ui.MUTED, Colors.Transparent, CycleRepeat, "Повтор");
            foreach (var b in new[] { bShuffle, Ui.IconButton("prev", 36, 20, Ui.TEXT, Colors.Transparent, () => P.Prev(), "Назад"), bPlay, Ui.IconButton("next", 36, 20, Ui.TEXT, Colors.Transparent, () => P.Next(false), "Дальше"), bRepeat }) { b.Margin = new Thickness(7, 0, 7, 0); ctl.Children.Add(b); }
            center.Children.Add(ctl);
            var sk = new Grid { Margin = new Thickness(0, 4, 0, 0) };
            sk.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(42) }); sk.ColumnDefinitions.Add(new ColumnDefinition()); sk.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(42) });
            bCur = Ui.Text("0:00", 11.5, Ui.MUTED); bCur.HorizontalAlignment = HorizontalAlignment.Right; bCur.VerticalAlignment = VerticalAlignment.Center; bCur.Margin = new Thickness(0, 0, 10, 0); sk.Children.Add(bCur);
            bSeek = new SeekBar(4, Ui.A(Colors.White, 0x30), Ui.TEXT); bSeek.Seeked += v => { if (P.Dur > 0) P.Seek(v * P.Dur); lyLast = -2; }; Grid.SetColumn(bSeek, 1); sk.Children.Add(bSeek);
            bDur = Ui.Text("0:00", 11.5, Ui.MUTED); bDur.VerticalAlignment = VerticalAlignment.Center; bDur.Margin = new Thickness(10, 0, 0, 0); Grid.SetColumn(bDur, 2); sk.Children.Add(bDur);
            center.Children.Add(sk);
            Grid.SetColumn(center, 1); g.Children.Add(center);
            // right: lyrics, queue, eq, volume
            var right = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Center };
            right.Children.Add(Ui.IconButton("lyrics", 36, 19, Ui.TEXT, Colors.Transparent, () => { OpenNP(); SetPane("lyrics"); }, "Текст"));
            right.Children.Add(Ui.IconButton("queue", 36, 19, Ui.TEXT, Colors.Transparent, () => { OpenNP(); SetPane("queue"); }, "Очередь"));
            right.Children.Add(Ui.IconButton("eq", 36, 19, Ui.TEXT, Colors.Transparent, OpenEqualizer, "Эквалайзер"));
            var vi = Ui.Icon("volume", 19, Ui.MUTED); vi.Margin = new Thickness(10, 0, 6, 0); vi.VerticalAlignment = VerticalAlignment.Center; right.Children.Add(vi);
            vol = new Slider { Width = 104, Minimum = 0, Maximum = 1, Value = Store.Num("volume", 1), VerticalAlignment = VerticalAlignment.Center, IsMoveToPointEnabled = true, Foreground = Ui.Br(Ui.TEXT) };
            vol.ValueChanged += (s, e) => { E.Volume(vol.Value); Store.Set("volume", vol.Value); };
            right.Children.Add(vol);
            right.Children.Add(Ui.IconButton("expand", 36, 18, Ui.TEXT, Colors.Transparent, OpenNP, "На весь экран"));
            Grid.SetColumn(right, 2); g.Children.Add(right);
            bar = new Border { Child = g, Background = Ui.Br(Ui.SURF), BorderBrush = Ui.Br(Ui.A(Colors.White, 0x10)), BorderThickness = new Thickness(0, 1, 0, 0), Visibility = Visibility.Collapsed };
            return bar;
        }
        static bool IsInside(DependencyObject d, DependencyObject parent) { while (d != null) { if (d == parent) return true; d = VisualTreeHelper.GetParent(d); } return false; }
        void RebuildPlayerBarColors() { PaintNP(); }
        void ToggleShuffle() { P.Shuffle = !P.Shuffle; Toast(P.Shuffle ? "Перемешивание включено" : "Перемешивание выключено"); PaintNP(); }
        void CycleRepeat() { P.Repeat = (P.Repeat + 1) % 3; Toast(P.Repeat == 0 ? "Повтор выключен" : P.Repeat == 1 ? "Повтор очереди" : "Повтор трека"); PaintNP(); }

        void PlayList(List<Track> l, int i, string name)
        {
            if (l == null || l.Count == 0) return;
            P.PlayList(l, i, name);
            if (Store.Bool("autoNP", true)) OpenNP();
        }

        // ═════════ Now Playing ═════════
        Grid npLayer, npMid; bool npOpen; Border npArt, npPlay, npLike, npDislike, npShuffle, npRepeat, tabLy, tabQ; TextBlock npTitle, npArtist, npSrc, npCur, npDur, lySrc; Border npBadgeHost;
        System.Windows.Controls.Image npBg; SeekBar npSeek; ScrollViewer qScroll; StackPanel qList; Grid lyBox; StackPanel lyPanel; TranslateTransform lyShift = new TranslateTransform(); string npPane = "lyrics";
        // the blocks of the screen; ApplyNPLayout() puts them where the settings say
        Grid npContent, npArtBox, npSeekRow; StackPanel npHead, npWho, npCtl, upList, clipBar; Border upFrame; ScrollViewer upScroll; TextBlock upHead, clipOffText; bool npSplit, npHero;
        Grid BuildNowPlaying()
        {
            var L = new Grid { Visibility = Visibility.Collapsed, Background = Ui.Br(Color.FromRgb(Ui.BG.R, Ui.BG.G, Ui.BG.B)), ClipToBounds = true };
            npBg = new System.Windows.Controls.Image { Stretch = Stretch.UniformToFill, Opacity = 0.75 };
            RenderOptions.SetBitmapScalingMode(npBg, BitmapScalingMode.HighQuality);
            L.Children.Add(npBg);
            clipHost = new Grid { Opacity = 0, IsHitTestVisible = false }; L.Children.Add(clipHost);
            L.Children.Add(new Border { IsHitTestVisible = false, Background = new LinearGradientBrush(new GradientStopCollection { new GradientStop(Ui.A(Ui.BG, 0x30), 0), new GradientStop(Ui.A(Ui.BG, 0x78), 0.55), new GradientStop(Ui.A(Ui.BG, 0xC8), 1) }, 90) });
            L.Children.Add(new Border { IsHitTestVisible = false, Background = new LinearGradientBrush(new GradientStopCollection { new GradientStop(Ui.A(Ui.BG, 0xB0), 0), new GradientStop(Ui.A(Ui.BG, 0x40), 0.45), new GradientStop(Ui.A(Ui.BG, 0x10), 1) }, 0) });
            var g = new Grid { Margin = new Thickness(32, 14, 32, 18) };
            g.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto }); g.RowDefinitions.Add(new RowDefinition());
            var top = new Grid();
            var topLeft = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Center };
            topLeft.Children.Add(Ui.IconButton("down", 42, 24, Ui.TEXT, Colors.Transparent, CloseNP, "Свернуть (Esc)"));
            // clip timing: shown while a clip plays behind the screen
            clipBar = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(10, 0, 0, 0), Visibility = Visibility.Collapsed, ToolTip = "Если клип отстаёт или спешит — подвиньте его. Запоминается для каждого трека" };
            var cl = Ui.Text("Клип", 12, Ui.MUTED, true); cl.VerticalAlignment = VerticalAlignment.Center; clipBar.Children.Add(cl);
            clipOffText = Ui.Text("синхр.", 12, Ui.TEXT, true);
            clipBar.Children.Add(SmallChip("−0,5 с", () => NudgeClip(-0.5))); clipBar.Children.Add(SmallChipEl(clipOffText, () => NudgeClip(0))); clipBar.Children.Add(SmallChip("+0,5 с", () => NudgeClip(0.5)));
            topLeft.Children.Add(clipBar);
            top.Children.Add(topLeft);
            npSrc = Ui.Text("", 12, Ui.MUTED, true); npSrc.HorizontalAlignment = HorizontalAlignment.Center; npSrc.VerticalAlignment = VerticalAlignment.Center; top.Children.Add(npSrc);
            var tools = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Center };
            tools.Children.Add(Ui.IconButton("share", 40, 20, Ui.TEXT, Colors.Transparent, () => { if (P.Cur != null) ShareTrack(P.Cur); }, "Поделиться треком"));
            tools.Children.Add(Ui.IconButton("plus", 40, 20, Ui.TEXT, Colors.Transparent, () => { if (P.Cur != null) AddToPlaylist(P.Cur); }, "В плейлист"));
            npShuffle = Ui.IconButton("shuffle", 40, 20, Ui.TEXT, Colors.Transparent, ToggleShuffle, "Перемешать"); tools.Children.Add(npShuffle);
            npRepeat = Ui.IconButton("repeat", 40, 20, Ui.TEXT, Colors.Transparent, CycleRepeat, "Повтор"); tools.Children.Add(npRepeat);
            tabLy = Ui.Pill(null, false, () => { if (Store.Bool("npClean", false)) SetClean(false); SetPane("lyrics"); }, "lyrics"); tabLy.ToolTip = "Текст"; tabLy.Margin = new Thickness(8, 0, 0, 0); tools.Children.Add(tabLy);
            tabQ = Ui.Pill(null, false, () => { if (Store.Bool("npClean", false)) SetClean(false); SetPane("queue"); }, "queue"); tabQ.ToolTip = "Очередь"; tabQ.Margin = new Thickness(6, 0, 0, 0); tools.Children.Add(tabQ);
            npClean = Ui.Pill(null, false, () => SetClean(!Store.Bool("npClean", false)), "expand"); npClean.ToolTip = "Скрыть текст — только обложка и управление"; npClean.Margin = new Thickness(6, 0, 6, 0); tools.Children.Add(npClean);
            tools.Children.Add(Ui.IconButton("layout", 40, 20, Ui.TEXT, Colors.Transparent, LayoutMenu, "Расположение: обложка, текст, очередь"));
            tools.Children.Add(Ui.IconButton("dots", 40, 22, Ui.TEXT, Colors.Transparent, () => { if (P.Cur != null) TrackMenu(P.Cur, null); }, "Ещё"));
            top.Children.Add(tools);
            g.Children.Add(top);

            npContent = new Grid { Margin = new Thickness(0, 6, 0, 0) };
            npContent.SizeChanged += (s, e) => SizeHero();
            Grid.SetRow(npContent, 1); g.Children.Add(npContent);
            // cover (click: it flips and tells about the track)
            npArt = new Border { CornerRadius = Ui.CR(18), Background = Ui.Br(Ui.S2), Effect = new DropShadowEffect { BlurRadius = 50, ShadowDepth = 14, Opacity = 0.5 } };
            npArtBox = new Grid { Margin = new Thickness(0, 4, 0, 0) };
            flipBox = new Grid { RenderTransformOrigin = new Point(0.5, 0.5), RenderTransform = new ScaleTransform(1, 1), Cursor = Cursors.Hand, ToolTip = "Нажмите — обложка перевернётся: исполнители, альбом, год", HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
            npBack = new Border { CornerRadius = Ui.CR(18), Background = Ui.Br(Ui.A(Ui.SURF, 0xF0)), BorderBrush = Ui.Br(Ui.A(Colors.White, 0x18)), BorderThickness = new Thickness(1), Visibility = Visibility.Collapsed, Padding = new Thickness(20, 16, 20, 16) };
            flipBox.Children.Add(npArt); flipBox.Children.Add(npBack);
            npArtBox.Children.Add(flipBox);
            flipBox.MouseLeftButtonUp += (s, e) => { if (P.Cur != null) FlipCover(); };
            npArtBox.SizeChanged += (s, e) => { double side = Math.Max(110, Math.Min(460, Math.Min(e.NewSize.Width, e.NewSize.Height))); npArt.Width = side; npArt.Height = side; npBack.Width = npHero ? side : Math.Max(side, 300); npBack.Height = side; };
            // title, artist with subscribe
            npHead = new StackPanel { MaxWidth = 720, VerticalAlignment = VerticalAlignment.Center };
            npTitle = Ui.Text("", 26, Ui.TEXT, true, true); npTitle.FontWeight = FontWeights.Bold; npTitle.TextWrapping = TextWrapping.Wrap; npTitle.TextTrimming = TextTrimming.CharacterEllipsis; npTitle.MaxHeight = 84;
            npHead.Children.Add(npTitle);
            npWho = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 6, 0, 0) };
            npBadgeHost = new Border { VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, 0, 8, 0) }; npWho.Children.Add(npBadgeHost);
            npArtist = Ui.Text("", 15, Ui.MUTED); npArtist.VerticalAlignment = VerticalAlignment.Center; npArtist.Cursor = Cursors.Hand; npArtist.ToolTip = "Открыть страницу исполнителя"; npArtist.MaxWidth = 420;
            npArtist.MouseLeftButtonUp += (s, e) => { if (P.Cur != null) { CloseNP(); OpenArtistFor(P.Cur); } };
            npArtist.MouseEnter += (s, e) => npArtist.TextDecorations = TextDecorations.Underline; npArtist.MouseLeave += (s, e) => npArtist.TextDecorations = null;
            npWho.Children.Add(npArtist);
            npFollowHost = new Border { VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(12, 0, 0, 0) }; npWho.Children.Add(npFollowHost);
            npHead.Children.Add(npWho);
            // seek bar
            npSeekRow = new Grid();
            npSeekRow.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(46) }); npSeekRow.ColumnDefinitions.Add(new ColumnDefinition()); npSeekRow.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(46) });
            npCur = Ui.Text("0:00", 12, Ui.MUTED); npCur.VerticalAlignment = VerticalAlignment.Center; npSeekRow.Children.Add(npCur);
            npSeek = new SeekBar(5, Ui.A(Colors.White, 0x38), Ui.TEXT); npSeek.Seeked += v => { if (P.Dur > 0) P.Seek(v * P.Dur); lyLast = -2; }; Grid.SetColumn(npSeek, 1); npSeekRow.Children.Add(npSeek);
            npDur = Ui.Text("0:00", 12, Ui.MUTED); npDur.VerticalAlignment = VerticalAlignment.Center; npDur.HorizontalAlignment = HorizontalAlignment.Right; Grid.SetColumn(npDur, 2); npSeekRow.Children.Add(npDur);
            // 💔  ←  ⏸  →  ♡
            npCtl = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 10, 0, 0) };
            npDislike = Ui.IconButton("broken", 50, 25, Ui.TEXT, Colors.Transparent, () => Dislike(P.Cur), "Не нравится — больше не предлагать");
            npPlay = Ui.IconButton("play", 72, 32, Ui.OnFill, Ui.Fill, () => P.Toggle(), "Пауза / играть (пробел)");
            npLike = Ui.IconButton("heartLine", 50, 25, Ui.TEXT, Colors.Transparent, Like, "Нравится");
            foreach (var b in new[] { npDislike, Ui.IconButton("prev", 56, 30, Ui.TEXT, Colors.Transparent, () => P.Prev(), "Назад"), npPlay, Ui.IconButton("next", 56, 30, Ui.TEXT, Colors.Transparent, () => P.Next(false), "Дальше"), npLike }) { b.Margin = new Thickness(12, 0, 12, 0); b.VerticalAlignment = VerticalAlignment.Center; npCtl.Children.Add(b); }
            // lyrics in a frame (or the queue)
            var frame = new Border { CornerRadius = Ui.CR(22), Background = Ui.Br(Ui.A(Colors.Black, 0x30)), BorderBrush = Ui.Br(Ui.A(Colors.White, 0x1C)), BorderThickness = new Thickness(1), Padding = new Thickness(20, 10, 20, 8) };
            npMid = new Grid(); frame.Child = npMid;
            npFrame = frame;
            lyBox = new Grid { ClipToBounds = true, Margin = new Thickness(0, 0, 0, 34) };
            lyBox.SizeChanged += (s, e) => { lyLast = -2; lyManual = DateTime.MinValue; };
            lyPanel = new StackPanel { RenderTransform = lyShift, VerticalAlignment = VerticalAlignment.Top };
            var lyCanvas = new Canvas(); lyCanvas.Children.Add(lyPanel); lyBox.Children.Add(lyCanvas);
            lyBox.SizeChanged += (s, e) => lyPanel.Width = Math.Max(100, e.NewSize.Width);   // a canvas never clips the long lyrics column to the box height
            lyBox.PreviewMouseWheel += (s, e) => { lyManual = DateTime.Now; var y = lyShift.Y + e.Delta * 0.6; lyShift.BeginAnimation(TranslateTransform.YProperty, null); lyShift.Y = ClampShift(y); e.Handled = true; };
            npMid.Children.Add(lyBox);
            var lyFoot = new Grid { VerticalAlignment = VerticalAlignment.Bottom };
            lySrc = Ui.Text("", 11, Ui.FAINT); lySrc.VerticalAlignment = VerticalAlignment.Center; lyFoot.Children.Add(lySrc);
            var off = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Right };
            lyOffText = Ui.Text("синхр.", 12, Ui.TEXT, true);
            off.Children.Add(SmallChip("−0,5 с", () => Nudge(-0.5))); off.Children.Add(SmallChipEl(lyOffText, () => Nudge(0))); off.Children.Add(SmallChip("+0,5 с", () => Nudge(0.5)));
            lyFoot.Children.Add(off);
            npMid.Children.Add(lyFoot);
            qList = new StackPanel(); qScroll = Ui.Scroll(qList); qScroll.Visibility = Visibility.Collapsed;
            npMid.Children.Add(qScroll);
            // "up next": the following tracks under the cover
            var ug = new Grid();
            ug.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto }); ug.RowDefinitions.Add(new RowDefinition());
            upHead = Ui.Text("Далее", 16, Ui.TEXT, true, true); upHead.FontWeight = FontWeights.Bold; upHead.Margin = new Thickness(8, 2, 0, 8); ug.Children.Add(upHead);
            upList = new StackPanel(); upScroll = Ui.Scroll(upList); Grid.SetRow(upScroll, 1); ug.Children.Add(upScroll);
            upFrame = new Border { Margin = new Thickness(0, 18, 0, 0), CornerRadius = Ui.CR(22), Background = Ui.Br(Ui.A(Colors.Black, 0x30)), BorderBrush = Ui.Br(Ui.A(Colors.White, 0x1C)), BorderThickness = new Thickness(1), Padding = new Thickness(10, 10, 10, 8), Child = ug };
            L.Children.Add(g);
            L.RenderTransform = new TranslateTransform();
            ApplyNPLayout();
            return L;
        }
        TextBlock lyOffText; DateTime lyManual = DateTime.MinValue; Border npFollowHost, npFrame, npClean;
        /// <summary>Clean view: no lyrics frame, just the cover, the title and the controls.</summary>
        void SetClean(bool on)
        {
            Store.Set("npClean", on);
            PaintTab(npClean, on);
            npClean.ToolTip = on ? "Показать текст" : "Скрыть текст — только обложка и управление";
            ApplyNPLayout();
        }

        // ── layout of Now Playing (Settings → «Сейчас играет», or the layout button on the screen) ──
        //   npLayout: "split" (player on one side, lyrics on the other) | "column" (everything in one centred column)
        //   npLySide: "right" | "left"   npUnder: "queue" | "none" (what sits under the cover)   npLyW: share of the width for the lyrics
        static void Place(Grid g, UIElement el, int row, int col) { Grid.SetRow(el, row); Grid.SetColumn(el, col); g.Children.Add(el); }
        void ApplyNPLayout()
        {
            if (npContent == null) return;
            bool clean = Store.Bool("npClean", false);
            npSplit = !clean && Store.Get("npLayout", "split") == "split";
            bool lyLeft = Store.Get("npLySide", "right") == "left";
            npHero = npSplit && Store.Get("npUnder", "queue") == "queue";
            double w = Math.Max(0.3, Math.Min(0.7, Store.Num("npLyW", 0.5)));
            foreach (var el in new FrameworkElement[] { npArtBox, npHead, npSeekRow, npCtl, npFrame, upFrame }) { var p = el.Parent as Panel; if (p != null) p.Children.Remove(el); }
            npContent.Children.Clear(); npContent.RowDefinitions.Clear(); npContent.ColumnDefinitions.Clear();

            var ha = npHero ? HorizontalAlignment.Left : HorizontalAlignment.Center;
            npHead.HorizontalAlignment = ha; npWho.HorizontalAlignment = ha; npTitle.HorizontalAlignment = ha;
            npTitle.TextAlignment = npHero ? TextAlignment.Left : TextAlignment.Center;
            npTitle.FontSize = npSplit ? 30 : 26;
            npHead.Margin = new Thickness(npHero ? 24 : 0, npHero ? 0 : 18, 0, 0);
            npSeekRow.Width = npSplit ? double.NaN : 560;
            npSeekRow.HorizontalAlignment = npSplit ? HorizontalAlignment.Stretch : HorizontalAlignment.Center;
            npSeekRow.Margin = new Thickness(0, npHero ? 20 : 14, 0, 0);
            foreach (FrameworkElement b in npCtl.Children) b.Margin = new Thickness(npSplit ? 8 : 12, 0, npSplit ? 8 : 12, 0);
            npArtBox.Width = double.NaN; npArtBox.Height = double.NaN;
            npFrame.MaxWidth = npSplit ? double.PositiveInfinity : 980;
            npFrame.Margin = new Thickness(0, npSplit ? 4 : 16, 0, 0);
            // with the queue under the cover the right frame is only for the lyrics
            tabLy.Visibility = npHero ? Visibility.Collapsed : Visibility.Visible; tabQ.Visibility = tabLy.Visibility;
            if (npHero && npPane != "lyrics") SetPane("lyrics");

            if (!npSplit)
            {
                npContent.RowDefinitions.Add(new RowDefinition { Height = new GridLength(1.05, GridUnitType.Star) });
                for (int k = 0; k < 3; k++) npContent.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
                npContent.RowDefinitions.Add(new RowDefinition { Height = clean ? new GridLength(0) : new GridLength(1, GridUnitType.Star), MinHeight = clean ? 0 : 150 });
                Place(npContent, npArtBox, 0, 0); Place(npContent, npHead, 1, 0); Place(npContent, npSeekRow, 2, 0); Place(npContent, npCtl, 3, 0);
                if (!clean) Place(npContent, npFrame, 4, 0);
            }
            else
            {
                var pc = new ColumnDefinition { Width = new GridLength(1 - w, GridUnitType.Star), MinWidth = 390 };
                var lc = new ColumnDefinition { Width = new GridLength(w, GridUnitType.Star), MinWidth = 300 };
                npContent.ColumnDefinitions.Add(lyLeft ? lc : pc); npContent.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(40) }); npContent.ColumnDefinitions.Add(lyLeft ? pc : lc);
                var side = new Grid();
                Place(npContent, side, 0, lyLeft ? 2 : 0);
                if (npHero)
                {
                    // cover and title on top, seek and buttons, then the next tracks
                    for (int k = 0; k < 3; k++) side.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
                    side.RowDefinitions.Add(new RowDefinition());
                    var hero = new Grid();
                    hero.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto }); hero.ColumnDefinitions.Add(new ColumnDefinition());
                    Place(hero, npArtBox, 0, 0); Place(hero, npHead, 0, 1);
                    Place(side, hero, 0, 0); Place(side, npSeekRow, 1, 0); Place(side, npCtl, 2, 0); Place(side, upFrame, 3, 0);
                }
                else
                {
                    // the player alone: a big cover over the title and the buttons
                    side.RowDefinitions.Add(new RowDefinition());
                    for (int k = 0; k < 3; k++) side.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
                    side.Margin = new Thickness(0, 0, 0, 24);
                    Place(side, npArtBox, 0, 0); Place(side, npHead, 1, 0); Place(side, npSeekRow, 2, 0); Place(side, npCtl, 3, 0);
                }
                Place(npContent, npFrame, 0, lyLeft ? 0 : 2);
            }
            SizeHero(); AlignLyrics();
            if (npHero) PaintUpNext();
            lyLast = -2;
        }
        /// <summary>Cover size next to the title: follows the width of the player side and the window height.</summary>
        void SizeHero()
        {
            if (!npHero || npContent == null || npContent.ActualWidth <= 0) return;
            double w = Math.Max(0.3, Math.Min(0.7, Store.Num("npLyW", 0.5)));
            double sideW = Math.Max(390, (npContent.ActualWidth - 40) * (1 - w));
            double s = Math.Max(130, Math.Min(300, Math.Min(sideW * 0.42, npContent.ActualHeight * 0.36)));
            npArtBox.Width = s; npArtBox.Height = s;
        }
        /// <summary>Lyrics are centred in one column and left-aligned next to the player.</summary>
        void AlignLyrics()
        {
            var ta = npSplit ? TextAlignment.Left : TextAlignment.Center;
            foreach (var c in lyPanel.Children) { var tb = c as TextBlock; if (tb == null || "msg".Equals(tb.Tag)) continue; tb.TextAlignment = ta; tb.RenderTransformOrigin = new Point(npSplit ? 0 : 0.5, 0.5); }
        }
        /// <summary>The next tracks of the queue, under the cover.</summary>
        void PaintUpNext()
        {
            if (upList == null || upFrame.Parent == null) return;
            upList.Children.Clear();
            int from = P.I + 1, n = 0;
            for (int i = from; i < P.List.Count && n < 60; i++, n++) upList.Children.Add(UpRow(P.List[i], i));
            int left = Math.Max(0, P.List.Count - from);
            upHead.Text = left > 0 ? "Далее · " + left : "Далее";
            if (n == 0) upList.Children.Add(Note(P.Cur != null && P.Cur.Src == "yt" ? "Очередь закончилась — дальше включатся похожие треки" : "Очередь закончилась"));
            upScroll.ScrollToTop();
        }
        FrameworkElement UpRow(Track t, int k)
        {
            var g = new Grid { Height = 54 };
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto }); g.ColumnDefinitions.Add(new ColumnDefinition()); g.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            var cv = Ui.Cover(t.Art, 42, 42, 8); cv.VerticalAlignment = VerticalAlignment.Center; g.Children.Add(cv);
            var m = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(12, 0, 10, 0) };
            m.Children.Add(Ui.Text(t.Title, 14, Ui.TEXT, true));
            var sub = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 3, 0, 0) };
            sub.Children.Add(Ui.Badge(t.Src, t.Kind)); var ar = Ui.Text(t.Artist, 12.5, Ui.MUTED); ar.Margin = new Thickness(7, 0, 0, 0); ar.VerticalAlignment = VerticalAlignment.Center; sub.Children.Add(ar);
            m.Children.Add(sub);
            Grid.SetColumn(m, 1); g.Children.Add(m);
            var d = Ui.Text(t.Duration > 0 ? Ui.Fmt(t.Duration) : t.DurText, 12, Ui.FAINT); d.VerticalAlignment = VerticalAlignment.Center; d.Margin = new Thickness(0, 0, 6, 0); Grid.SetColumn(d, 2); g.Children.Add(d);
            var row = new Border { Child = g, CornerRadius = Ui.CR(10), Padding = new Thickness(6, 0, 6, 0), Background = Ui.Br(Colors.Transparent), ToolTip = "Играть сейчас · правая кнопка — меню" };
            Ui.Click(row, () => P.PlayAt(k), Ui.A(Colors.White, 0x12));
            row.MouseRightButtonUp += (s, e) => TrackMenu(t, null);
            return row;
        }
        /// <summary>Quick layout picker on the Now Playing screen (the same choices as in Settings).</summary>
        void LayoutMenu()
        {
            var sp = new StackPanel();
            sp.Children.Add(DialogTitle("Расположение"));
            sp.Children.Add(LayoutChoices(() => { ApplyNPLayout(); LayoutMenu(); }));
            OpenDialog(sp, 520);
        }
        /// <summary>Choice rows for the layout; after a change: apply (and repaint whoever shows them).</summary>
        FrameworkElement LayoutChoices(Action changed)
        {
            var sp = new StackPanel();
            Action<string, string> set = (k, v) => { Store.Set(k, v); if (k != "npClean" && Store.Bool("npClean", false)) Store.Set("npClean", false); changed(); };
            sp.Children.Add(Choice("Вид", Store.Get("npLayout", "split"), new[] { "split", "Две колонки", "column", "Одна колонка" }, v => set("npLayout", v)));
            bool split = Store.Get("npLayout", "split") == "split";
            if (split)
            {
                sp.Children.Add(Choice("Текст песни", Store.Get("npLySide", "right"), new[] { "right", "Справа", "left", "Слева" }, v => set("npLySide", v)));
                sp.Children.Add(Choice("Под обложкой", Store.Get("npUnder", "queue"), new[] { "queue", "Следующие треки", "none", "Ничего — большая обложка" }, v => set("npUnder", v)));
                var cur = Store.Num("npLyW", 0.5);
                string curS = cur < 0.45 ? "0.4" : cur > 0.55 ? "0.6" : "0.5";
                sp.Children.Add(Choice("Ширина текста", curS, new[] { "0.4", "Узкий", "0.5", "Половина экрана", "0.6", "Широкий" }, v => { Store.Set("npLyW", double.Parse(v, System.Globalization.CultureInfo.InvariantCulture)); if (Store.Bool("npClean", false)) Store.Set("npClean", false); changed(); }));
            }
            return sp;
        }
        FrameworkElement Choice(string title, string cur, string[] opts, Action<string> pick)
        {
            var sp = new StackPanel { Margin = new Thickness(0, 0, 0, 14) };
            var t = Ui.Text(title, 13, Ui.MUTED, true); t.Margin = new Thickness(2, 0, 0, 8); sp.Children.Add(t);
            var wp = new WrapPanel();
            for (int i = 0; i + 1 < opts.Length; i += 2) { var v = opts[i]; var c = Ui.Chip(opts[i + 1], v == cur, () => { if (v != cur) pick(v); }); c.Margin = new Thickness(0, 0, 8, 8); wp.Children.Add(c); }
            sp.Children.Add(wp);
            return sp;
        }
        static string Norm(string s) { return Regex.Replace((s ?? "").ToLowerInvariant(), @"[^\p{L}\p{N}]", ""); }
        Grid flipBox; Border npBack; bool flipped, flipping; string backFor;
        void FlipCover()
        {
            if (flipping) return;
            flipping = true;
            var st = (ScaleTransform)flipBox.RenderTransform;
            var half = new System.Windows.Media.Animation.DoubleAnimation(1, 0, TimeSpan.FromMilliseconds(170)) { EasingFunction = new System.Windows.Media.Animation.QuadraticEase { EasingMode = System.Windows.Media.Animation.EasingMode.EaseIn } };
            half.Completed += (s, e) =>
            {
                flipped = !flipped;
                npArt.Visibility = flipped ? Visibility.Collapsed : Visibility.Visible;
                npBack.Visibility = flipped ? Visibility.Visible : Visibility.Collapsed;
                if (flipped && P.Cur != null && backFor != P.Cur.Key) { backFor = P.Cur.Key; var sp = new StackPanel(); var sv = Ui.Scroll(sp); npBack.Child = sv; FillTrackInfo(sp, P.Cur, true); }
                var back = new System.Windows.Media.Animation.DoubleAnimation(0, 1, TimeSpan.FromMilliseconds(220)) { EasingFunction = new System.Windows.Media.Animation.BackEase { Amplitude = 0.25, EasingMode = System.Windows.Media.Animation.EasingMode.EaseOut } };
                back.Completed += (a, b) => flipping = false;
                st.BeginAnimation(ScaleTransform.ScaleXProperty, back);
            };
            st.BeginAnimation(ScaleTransform.ScaleXProperty, half);
        }
        void UnflipCover() { if (flipped && !flipping) FlipCover(); backFor = null; }
        readonly System.Diagnostics.Stopwatch lyClock = System.Diagnostics.Stopwatch.StartNew(); double lyPrev = -1;
        double ClampShift(double y) { double h = lyBox.ActualHeight, ph = lyPanel.ActualHeight; if (h <= 0) return y; return Math.Max(Math.Min(h * 0.5, -ph + h * 0.5), Math.Min(h * 0.5, y)); }

        // ── backdrop: the cover blurred once into a small bitmap (no live blur, so lyrics stay smooth) ──
        void SetBackdrop(string url)
        {
            if (string.IsNullOrEmpty(url) || !url.StartsWith("http")) { npBg.Source = null; return; }
            try
            {
                var bi = new System.Windows.Media.Imaging.BitmapImage();
                bi.BeginInit(); bi.UriSource = new Uri(url); bi.DecodePixelWidth = 120; bi.CacheOption = System.Windows.Media.Imaging.BitmapCacheOption.OnLoad; bi.EndInit();
                Action make = () =>
                {
                    var holder = new Grid { Width = 120, Height = 120, ClipToBounds = true };
                    holder.Children.Add(new System.Windows.Controls.Image { Source = bi, Stretch = Stretch.UniformToFill, Margin = new Thickness(-22), Effect = new BlurEffect { Radius = 16 } });
                    holder.Measure(new Size(120, 120)); holder.Arrange(new Rect(0, 0, 120, 120)); holder.UpdateLayout();
                    var rtb = new System.Windows.Media.Imaging.RenderTargetBitmap(120, 120, 96, 96, PixelFormats.Pbgra32); rtb.Render(holder); rtb.Freeze();
                    npBg.Source = rtb;
                };
                if (bi.IsDownloading) bi.DownloadCompleted += (s, e) => make(); else make();
            }
            catch { npBg.Source = null; }
        }

        // ── the music video behind Now Playing (only on this screen, muted, follows the song) ──
        string lastClipId, lastClipFor;
        Grid clipHost; Microsoft.Web.WebView2.Wpf.WebView2CompositionControl clipView; string clipFor, clipId; bool clipReady, clipPlaying;
        async void CheckClip()
        {
            var t = P.Cur;
            if (!npOpen || t == null || t.Src != "yt" || !Store.Bool("clipBg", false)) { StopClip(); return; }
            if (clipFor == t.Key) return;
            clipFor = t.Key;
            var r = await E.Eng("clip", "videoId", t.VideoId);
            if (P.Cur == null || P.Cur.Key != t.Key || !npOpen) return;
            var id = J.S(r, "clip");
            if (id.Length == 0)
            {
                var baseTitle = Norm(Regex.Replace(Clean(t.Title), @"\s*[(\[].*$", ""));
                var artist = Norm(Regex.Split(t.Artist, @",| и | & | feat", RegexOptions.IgnoreCase)[0]);
                var s = await E.Eng("search", "q", t.Title + " " + Regex.Split(t.Artist, @",| и | & ", RegexOptions.IgnoreCase)[0] + " official video", "low", true);
                if (P.Cur == null || P.Cur.Key != t.Key || !npOpen) return;
                var bad = new Regex("lyric|текст|karaoke|караоке|visuali|audio|slowed|sped|reverb|8d|nightcore|cover|live|концерт", RegexOptions.IgnoreCase);
                var cands = Track.List(J.A(s, "tracks"), "yt").Where(x => x.Kind == "video" && baseTitle.Length > 1 && Norm(x.Title).Contains(baseTitle) && (artist.Length == 0 || Norm(x.Artist + x.Title).Contains(artist)) && !bad.IsMatch(x.Title)).ToList();
                var hit = cands.FirstOrDefault(x => Regex.IsMatch(x.Title, "official|video|клип", RegexOptions.IgnoreCase)) ?? cands.FirstOrDefault();
                if (hit != null) id = hit.VideoId;
            }
            if (id.Length == 0 || (id == lastClipId && lastClipFor != t.Key)) { StopClip(); return; }   // never carry one clip over to another track
            lastClipId = id; lastClipFor = t.Key;
            await EnsureClipView();
            if (clipView == null || clipView.CoreWebView2 == null) return;
            clipId = id; clipPlaying = false;
            try { await clipView.CoreWebView2.ExecuteScriptAsync("window.loadClip && loadClip(" + J.Str(id) + "," + ((int)Math.Max(0, P.Time + ClipOff())).ToString() + ")"); } catch { }
        }
        async Task EnsureClipView()
        {
            if (clipView != null) { if (!clipReady) await Task.Delay(1500); return; }
            try
            {
                clipView = new Microsoft.Web.WebView2.Wpf.WebView2CompositionControl { IsHitTestVisible = false };
                clipHost.Children.Add(clipView); clipHost.Children.Add(new Border { Background = Ui.Br(Ui.A(Colors.Black, 0x78)), IsHitTestVisible = false });
                await clipView.EnsureCoreWebView2Async(E.Env);
                var c = clipView.CoreWebView2;
                c.IsMuted = true;
                c.Settings.AreDefaultContextMenusEnabled = false;
                c.Settings.AreDevToolsEnabled = false;
                E.Block(c);
                // inside the YouTube player frame: hide every button, title, pause sign and end screen — only the picture stays;
                // the frame also follows the song to the frame (speeds up or slows down a little instead of jumping)
                try { await c.AddScriptToExecuteOnDocumentCreatedAsync(ClipFrameJs); } catch { }
                try { c.FrameCreated += (s, e) => { var f = e.Frame; try { f.DOMContentLoaded += (a, b) => { try { var _ = f.ExecuteScriptAsync(ClipFrameJs); } catch { } }; } catch { } }; } catch { }
                c.AddWebResourceRequestedFilter("https://youplay.local/*", Microsoft.Web.WebView2.Core.CoreWebView2WebResourceContext.All);
                c.WebResourceRequested += (s, e) => { if (e.Request.Uri.StartsWith("https://youplay.local/")) e.Response = E.Env.CreateWebResourceResponse(new System.IO.MemoryStream(System.Text.Encoding.UTF8.GetBytes(ClipHtml)), 200, "OK", "Content-Type: text/html; charset=utf-8"); };
                c.WebMessageReceived += (s, e) =>
                {
                    var m = J.Parse(e.TryGetWebMessageAsString());
                    if (J.S(m, "ev") == "ready") clipReady = true;
                    else if (J.S(m, "ev") == "playing") { if (!clipPlaying && clipId != null) { clipPlaying = true; Ui.Fade(clipHost, 1, 900); clipBar.Visibility = Visibility.Visible; PaintClipOff(); } }
                    else if (J.S(m, "ev") == "error") StopClip();
                };
                var done = new TaskCompletionSource<bool>();
                c.NavigationCompleted += (s, e) => done.TrySetResult(true);
                c.Navigate("https://youplay.local/clip.html");
                await done.Task; await Task.Delay(1200);
            }
            catch { clipView = null; }
        }
        void StopClip()
        {
            clipPlaying = false; clipId = null;
            Ui.Fade(clipHost, 0, 300);
            if (clipBar != null) clipBar.Visibility = Visibility.Collapsed;
            try { if (clipView != null && clipView.CoreWebView2 != null) clipView.CoreWebView2.ExecuteScriptAsync("window.stopClip && stopClip()"); } catch { }
        }
        /// <summary>Every tick (250 ms): the song position, so the clip keeps step with it.</summary>
        void SyncClip()
        {
            if (clipView == null || clipId == null || clipView.CoreWebView2 == null) return;
            var inv = System.Globalization.CultureInfo.InvariantCulture;
            try { clipView.CoreWebView2.ExecuteScriptAsync("window.syncClip && syncClip(" + (P.Smooth + ClipOff()).ToString("0.000", inv) + "," + (P.Playing ? "true" : "false") + ")"); } catch { }
        }
        // per-track shift of the clip against the song (a clip often starts with an intro the song does not have)
        double ClipOff() { var o = Store.Obj("clipOffsets"); return P.Cur != null && o != null ? J.D(o, P.Cur.Key) : 0; }
        void PaintClipOff() { var o = ClipOff(); clipOffText.Text = o == 0 ? "синхр." : (o > 0 ? "+" : "") + o.ToString("0.0").Replace('.', ',') + " с"; }
        void NudgeClip(double d)
        {
            if (P.Cur == null) return;
            var o = Store.Obj("clipOffsets") ?? new Dictionary<string, object>();
            o[P.Cur.Key] = d == 0 ? 0 : Math.Round((ClipOff() + d) * 10) / 10; Store.Set("clipOffsets", o); PaintClipOff(); SyncClip();
        }
        const string ClipHtml = @"<!doctype html><html><head><meta charset='utf-8'><style>html,body{margin:0;height:100%;background:#000;overflow:hidden}#p,iframe{position:fixed;left:-6vw;top:-6vh;width:112vw!important;height:112vh!important;border:0;pointer-events:none}</style></head><body><div id='p'></div>
<script>
function send(o){try{chrome.webview.postMessage(JSON.stringify(o));}catch(e){}}
var pl=null,want=null,frameOk=false,lastApi=0;
window.addEventListener('message',function(e){if(e.data&&e.data.yp==='frameok')frameOk=true;});
function onYouTubeIframeAPIReady(){send({ev:'ready'});if(want)loadClip(want[0],want[1]);}
window.loadClip=function(id,t){if(!window.YT||!YT.Player){want=[id,t];return;}if(pl&&pl.loadVideoById){pl.loadVideoById({videoId:id,startSeconds:Math.max(0,t)});pl.mute();return;}
pl=new YT.Player('p',{videoId:id,playerVars:{autoplay:1,mute:1,controls:0,disablekb:1,fs:0,iv_load_policy:3,modestbranding:1,rel:0,playsinline:1,cc_load_policy:0,start:Math.max(0,Math.floor(t))},
events:{onReady:function(e){e.target.mute();e.target.setVolume(0);e.target.playVideo();},onStateChange:function(e){if(e.data===1)send({ev:'playing'});},onError:function(){send({ev:'error'});}}});};
window.syncClip=function(t,playing){
var f=document.querySelector('iframe');if(f&&f.contentWindow){try{f.contentWindow.postMessage({yp:'sync',t:t,playing:playing,at:Date.now()},'*');}catch(e){}}
if(frameOk||!pl||!pl.getCurrentTime||Date.now()-lastApi<1500)return;lastApi=Date.now();
try{if(!pl.isMuted())pl.mute();pl.setVolume(0);}catch(e){}var tt=Math.max(0,t);if(Math.abs(pl.getCurrentTime()-tt)>0.8)pl.seekTo(tt,true);var s=pl.getPlayerState();if(playing&&s!==1)pl.playVideo();if(!playing&&s===1)pl.pauseVideo();};
window.stopClip=function(){if(pl&&pl.stopVideo)pl.stopVideo();};
</script><script src='https://www.youtube.com/iframe_api'></script></body></html>";
        // runs inside the YouTube embed frame only
        const string ClipFrameJs = @"(function(){
if(window.__ypClip||!/(^|\.)youtube(-nocookie)?\.com$/.test(location.hostname)||location.pathname.indexOf('/embed/')!==0)return;window.__ypClip=1;
var css='.html5-video-player>:not(.html5-video-container){display:none!important}'+
'.ytp-chrome-top,.ytp-chrome-bottom,.ytp-gradient-top,.ytp-gradient-bottom,.ytp-pause-overlay,.ytp-large-play-button,.ytp-spinner,.ytp-watermark,.ytp-ce-element,.ytp-endscreen-content,.ytp-cards-teaser,.ytp-paid-content-overlay,.ytp-impression-link,.ytp-show-cards-title,.ytp-title,.ytp-youtube-button,.ytp-contextmenu,.ytp-tooltip,.ytp-bezel,.ytp-bezel-text-wrapper,.ytp-caption-window-container,.iv-branding,.annotation{display:none!important}'+
'html,body,#player,.html5-video-player{background:#000!important;cursor:none!important}'+
'.html5-video-container,video.html5-main-video{position:absolute!important;left:0!important;top:0!important;width:100%!important;height:100%!important}video.html5-main-video{object-fit:cover!important}';
function addCss(){if(document.getElementById('yp-clip-css'))return;var s=document.createElement('style');s.id='yp-clip-css';s.textContent=css;(document.head||document.documentElement).appendChild(s);}
if(document.documentElement)addCss();document.addEventListener('DOMContentLoaded',addCss);
var S=null,told=false;
window.addEventListener('message',function(e){var d=e.data;if(!d||d.yp!=='sync')return;S=d;step();});
function step(){
var v=document.querySelector('video');if(!v||!S)return;
if(!told){told=true;try{parent.postMessage({yp:'frameok'},'*');}catch(x){}}
addCss();v.muted=true;
var tgt=S.t+(S.playing?Math.min(1,(Date.now()-S.at)/1000):0),dur=isFinite(v.duration)?v.duration:0;
if(tgt<0){if(!v.paused)v.pause();if(v.currentTime>0.05)v.currentTime=0;v.playbackRate=1;return;}
if(dur&&tgt>dur-0.1){if(!v.paused)v.pause();return;}
if(!S.playing){if(!v.paused)v.pause();if(Math.abs(v.currentTime-tgt)>0.3)v.currentTime=tgt;v.playbackRate=1;return;}
var d=v.currentTime-tgt;
if(Math.abs(d)>1||(v.readyState<3&&Math.abs(d)>0.4)){v.currentTime=tgt+0.12;v.playbackRate=1;}
else{var r=Math.abs(d)<0.04?1:1-Math.max(-0.15,Math.min(0.15,d*0.8));if(Math.abs(v.playbackRate-r)>0.004)v.playbackRate=r;}
if(v.paused){var p=v.play();if(p&&p.catch)p.catch(function(){});}
}
setInterval(step,200);
})();";
        Border SmallChip(string s, Action a) { return SmallChipEl(Ui.Text(s, 12, Ui.TEXT, true), a); }
        Border SmallChipEl(TextBlock t, Action a) { t.VerticalAlignment = VerticalAlignment.Center; return Ui.Click(new Border { Height = 30, Padding = new Thickness(12, 0, 12, 0), CornerRadius = Ui.CR(15), Background = Ui.Br(Ui.A(Colors.White, 0x18)), Child = t, Margin = new Thickness(6, 0, 0, 0) }, a, Ui.A(Colors.White, 0x2A)); }
        void SetPane(string p)
        {
            npPane = p;
            bool ly = p == "lyrics";
            lyBox.Visibility = ly ? Visibility.Visible : Visibility.Collapsed;
            ((FrameworkElement)npMid.Children[1]).Visibility = ly ? Visibility.Visible : Visibility.Collapsed;
            qScroll.Visibility = ly ? Visibility.Collapsed : Visibility.Visible;
            PaintTab(tabLy, ly); PaintTab(tabQ, !ly);
            if (!ly) PaintQueue();
            lyLast = -2;
        }
        void PaintTab(Border b, bool on)
        {
            b.Background = Ui.Br(on ? Ui.Fill : Ui.A(Colors.White, 0x1C));
            var sp = b.Child as StackPanel; if (sp == null) return;
            foreach (var c in sp.Children) { var t = c as TextBlock; if (t != null) t.Foreground = Ui.Br(on ? Ui.OnFill : Ui.TEXT); var f = c as FrameworkElement; if (f is Viewbox) Ui.Recolor(f, on ? Ui.OnFill : Ui.TEXT); }
        }
        void OpenNP()
        {
            if (P.Cur == null || npOpen) return;
            npOpen = true; npLayer.Visibility = Visibility.Visible;
            var tt = (TranslateTransform)npLayer.RenderTransform;
            tt.BeginAnimation(TranslateTransform.YProperty, new DoubleAnimation(ActualHeight, 0, TimeSpan.FromMilliseconds(340)) { EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut } });
            PaintNP(); SetPane(npPane); SetClean(Store.Bool("npClean", false));
            clipFor = null; CheckClip();
        }
        void CloseNP()
        {
            if (!npOpen) return;
            npOpen = false; StopClip(); clipFor = null;
            var tt = (TranslateTransform)npLayer.RenderTransform;
            var a = new DoubleAnimation(0, ActualHeight, TimeSpan.FromMilliseconds(260)) { EasingFunction = new CubicEase { EasingMode = EasingMode.EaseIn } };
            a.Completed += (s, e) => { if (!npOpen) npLayer.Visibility = Visibility.Collapsed; };
            tt.BeginAnimation(TranslateTransform.YProperty, a);
        }
        void PaintQueue()
        {
            qList.Children.Clear();
            if (P.List.Count == 0) { qList.Children.Add(Note("Очередь пуста")); return; }
            var hdr = Ui.Text("Очередь · " + (P.Name.Length > 0 ? P.Name : "Сейчас играет"), 18, Ui.TEXT, true, true); hdr.Margin = new Thickness(6, 0, 0, 12); qList.Children.Add(hdr);
            for (int i = 0; i < P.List.Count; i++)
            {
                int k = i; var row = (Border)Row(P.List[i], P.List, i, P.Name, null);
                row.MouseLeftButtonUp += (s, e) => { P.PlayAt(k); e.Handled = true; };
                qList.Children.Add(row);
            }
            if (P.I > 2) Dispatcher.BeginInvoke((Action)(() => qScroll.ScrollToVerticalOffset(Math.Max(0, (P.I - 2) * 58))), System.Windows.Threading.DispatcherPriority.Loaded);
        }
        void PaintNP()
        {
            var t = P.Cur;
            Ui.SetIcon(bPlay, P.Playing ? "pause" : "play", Ui.OnFill);
            bool l = LikedNow();
            Ui.SetIcon(bLike, l ? "heart" : "heartLine", l ? Ui.Accent : Ui.TEXT);
            Ui.SetIcon(bShuffle, "shuffle", P.Shuffle ? Ui.Accent : Ui.MUTED);
            Ui.SetIcon(bRepeat, P.Repeat == 2 ? "repeat1" : "repeat", P.Repeat > 0 ? Ui.Accent : Ui.MUTED);
            if (t == null) return;
            npTitle.Text = t.Title; npArtist.Text = t.Artist; npBadgeHost.Child = Ui.Badge(t.Src, t.Kind); PaintFollow();
            npSrc.Text = (P.Name.Length > 0 ? P.Name : "Сейчас играет").ToUpperInvariant();
            Ui.SetIcon(npPlay, P.Playing ? "pause" : "play", Ui.OnFill);
            Ui.SetIcon(npLike, l ? "heart" : "heartLine", l ? Ui.Accent : Ui.TEXT);
            Ui.SetIcon(npDislike, "broken", IsDisliked(t) || t.Disliked ? Ui.Accent : Ui.TEXT);
            Ui.SetIcon(npShuffle, "shuffle", P.Shuffle ? Ui.Accent : Ui.TEXT);
            Ui.SetIcon(npRepeat, P.Repeat == 2 ? "repeat1" : "repeat", P.Repeat > 0 ? Ui.Accent : Ui.TEXT);
        }

        // ═════════ player events ═════════
        string lastArt = "", lastKey = "";
        void OnTrack()
        {
            var t = P.Cur; if (t == null) return;
            bar.Visibility = Visibility.Visible;
            bTitle.Text = t.Title; bArtist.Text = t.Artist;
            Title = (t.Title.Length > 0 ? t.Title + " — " : "") + "YouPlay";
            if (t.Art != lastArt)
            {
                lastArt = t.Art;
                Ui.Load(barArt, t.Art, 64, "music"); Ui.Load(npArt, t.Art, 900, "music");
                SetBackdrop(t.Art);
            }
            if (t.Key != lastKey)
            {
                lastKey = t.Key;
                var recent = Store.List("recent").Where(x => Track.From(x, "yt").Key != t.Key).Take(23).ToList(); recent.Insert(0, t.Json()); Store.SetList("recent", recent);
                LoadLyrics(t);
                UnflipCover(); StopClip(); clipFor = null; if (npOpen) Dispatcher.BeginInvoke((Action)(async () => { await Task.Delay(2500); CheckClip(); }));
                if (npOpen && npPane == "queue") PaintQueue();
                if (npHero) PaintUpNext();
                if (clipOffText != null) PaintClipOff();
            }
            PaintNP();
        }
        void OnPlayState() { PaintNP(); }
        void Tick()
        {
            P.Tick();
            if (P.Cur == null) return;
            double p = P.Dur > 0 ? Math.Min(1, P.Time / P.Dur) : 0;
            bSeek.Set(p); bCur.Text = Ui.Fmt(P.Time); bDur.Text = Ui.Fmt(P.Dur);
            if (npOpen) { npSeek.Set(p); npCur.Text = Ui.Fmt(P.Time); npDur.Text = Ui.Fmt(P.Dur); SyncClip(); }
        }

        // ═════════ lyrics: LRCLIB (synced, word by word), YouTube Music as a fallback ═════════
        class Line { public double T; public string Text; public double[] Ws, We; public TextBlock View; public List<Run> Runs; }
        readonly List<Line> ly = new List<Line>();
        int lyReq, lyLast = -2; double lyDur, smooth; bool lyTempo; DateTime lyFrame = DateTime.MinValue;
        static readonly Regex TEMPO = new Regex("(slowed|sped|speed up|nightcore|daycore)", RegexOptions.IgnoreCase);
        static string Clean(string t) { t = Regex.Replace(t, @"\s*[(\[][^)\]]*(slowed|sped|reverb|nightcore|official|video|audio|lyric|mv|remaster|hd|hq|клип)[^)\]]*[)\]]", "", RegexOptions.IgnoreCase); return Regex.Replace(t, @"\s*-\s*(official|lyric).*$", "", RegexOptions.IgnoreCase).Trim(); }
        void LyMsg(string s) { lyPanel.Children.Clear(); ly.Clear(); lyShift.BeginAnimation(TranslateTransform.YProperty, null); lyShift.Y = 120; var t = Ui.Wrap(s, 18, Ui.MUTED, true); t.Tag = "msg"; t.TextAlignment = TextAlignment.Center; t.Margin = new Thickness(0, 0, 0, 0); lyPanel.Children.Add(t); }
        async void LoadLyrics(Track it)
        {
            int my = ++lyReq; lyLast = -2; lyDur = 0; lySrc.Text = ""; PaintOffset();
            LyMsg("Ищу текст…");
            if (it.Title.Length == 0) { LyMsg("Текст не найден"); return; }
            if (!Online) { LyMsg("Текст недоступен без интернета"); return; }
            lyTempo = TEMPO.IsMatch(it.Title);
            string a = Regex.Split(Track.CleanArtist(it.Artist), @"•|·|,| и | & | feat\.| ft\.| x ", RegexOptions.IgnoreCase)[0];
            a = Regex.Replace(Regex.Replace(a, @"\s*-\s*topic$", "", RegexOptions.IgnoreCase), "vevo$", "", RegexOptions.IgnoreCase).Trim();
            string t = Clean(it.Title);
            if (a.Length > 0 && t.StartsWith(a, StringComparison.CurrentCultureIgnoreCase)) { var r = Regex.Replace(t.Substring(a.Length), @"^\s*[—–-]\s*", ""); if (r.Length > 0) t = r; }
            bool net = false; Dictionary<string, object> res = null;
            Func<string, Task<Dictionary<string, object>>> get = async url => { for (int k = 0; k < 2; k++) { var r = await Http.Get(url); int st = (int)J.D(r, "status"); if (st == 200) return r; if (st == 404) return null; net = true; } return null; };
            Func<Dictionary<string, object>, Dictionary<string, object>> best = r =>
            {
                if (r == null) return null;
                object parsed; try { parsed = J.Ser.DeserializeObject(J.S(r, "body")); } catch { return null; }
                var arr = parsed as object[]; if (arr == null) return null;
                Dictionary<string, object> b = null; double score = -1e9;
                foreach (var o in arr) { var x = o as Dictionary<string, object>; if (x == null) continue; double sc = (J.S(x, "syncedLyrics").Length > 0 ? 1000 : 0) - Math.Abs(J.D(x, "duration") - (P.Dur > 0 ? P.Dur : J.D(x, "duration"))); if (sc > score) { score = sc; b = x; } }
                return b;
            };
            if (!lyTempo)
            {
                var r = await get("https://lrclib.net/api/get?track_name=" + Http.Enc(t) + "&artist_name=" + Http.Enc(a) + (it.Duration > 0 ? "&duration=" + (int)it.Duration : ""));
                if (r != null) { var o = J.Parse(J.S(r, "body")); if (J.S(o, "syncedLyrics").Length > 0) res = o; }
            }
            if (res == null) res = best(await get("https://lrclib.net/api/search?track_name=" + Http.Enc(t) + "&artist_name=" + Http.Enc(a)));
            if (res == null || J.S(res, "syncedLyrics").Length == 0) { var b2 = best(await get("https://lrclib.net/api/search?q=" + Http.Enc(t + " " + a))); if (b2 != null && (res == null || J.S(b2, "syncedLyrics").Length > 0)) res = b2; }
            if (my != lyReq) return;
            if (res == null || J.S(res, "syncedLyrics").Length == 0)
            {
                // Textyl: synced lyrics for many tracks LRCLIB does not have
                var tx = await Http.Get("https://api.textyl.co/api/lyrics?q=" + Http.Enc(a + " " + t));
                if (my != lyReq) return;
                if ((int)J.D(tx, "status") == 200)
                {
                    object parsed = null; try { parsed = J.Ser.DeserializeObject(J.S(tx, "body")); } catch { }
                    var arr = parsed as object[];
                    if (arr != null && arr.Length > 3)
                    {
                        var sb = new System.Text.StringBuilder();
                        foreach (var o in arr) { var x = o as Dictionary<string, object>; if (x == null) continue; double sec = J.D(x, "seconds"); sb.AppendFormat("[{0:00}:{1:00.00}]{2}\n", (int)(sec / 60), sec % 60, J.S(x, "lyrics")); }
                        res = J.Make("syncedLyrics", sb.ToString().Replace(',', '.'), "duration", 0, "via", "Textyl");
                    }
                }
            }
            if (res == null || (J.S(res, "syncedLyrics").Length == 0 && J.S(res, "plainLyrics").Length == 0))
            {
                var ov = await Http.Get("https://api.lyrics.ovh/v1/" + Http.Enc(a) + "/" + Http.Enc(t));
                if (my != lyReq) return;
                var lyr = (int)J.D(ov, "status") == 200 ? J.S(J.Parse(J.S(ov, "body")), "lyrics").Trim() : "";
                if (lyr.Length > 20) res = J.Make("plainLyrics", lyr, "via", "lyrics.ovh");
            }
            bool ytm = false;
            if ((res == null || (J.S(res, "syncedLyrics").Length == 0 && J.S(res, "plainLyrics").Length == 0)) && it.Src == "yt")
            {
                for (int k = 0; k < 3 && my == lyReq; k++)
                {
                    await Task.Delay(1500 + k * 1500);
                    if (my != lyReq || P.Cur == null || P.Cur.Key != it.Key) return;
                    var y = await E.Eng("lyrics", "videoId", it.VideoId);
                    if (J.S(y, "text").Length > 0) { res = J.Make("plainLyrics", J.S(y, "text")); ytm = true; break; }
                }
            }
            if (my != lyReq) return;
            ShowLyrics(res, net, ytm);
        }
        void ShowLyrics(Dictionary<string, object> res, bool net, bool ytm)
        {
            ly.Clear(); lyPanel.Children.Clear(); lyLast = -2;
            lyDur = res == null ? 0 : J.D(res, "duration");
            string synced = res == null ? "" : J.S(res, "syncedLyrics"), plain = res == null ? "" : J.S(res, "plainLyrics");
            if (synced.Length > 0)
            {
                var tag = new Regex(@"\[(\d+):(\d+(?:\.\d+)?)\]");
                foreach (var raw in synced.Split('\n'))
                {
                    var txt = Regex.Replace(Regex.Replace(Regex.Replace(raw, @"\[[^\]]*\]", ""), "<[^>]*>", ""), @"\s+", " ").Trim();
                    foreach (Match m in tag.Matches(raw)) ly.Add(new Line { T = int.Parse(m.Groups[1].Value) * 60 + double.Parse(m.Groups[2].Value, System.Globalization.CultureInfo.InvariantCulture), Text = txt });
                }
                ly.Sort((x, y) => x.T.CompareTo(y.T));
                for (int i = 0; i < ly.Count; i++)
                {
                    var l = ly[i];
                    double end = i + 1 < ly.Count ? Math.Min(ly[i + 1].T, l.T + 9) : l.T + 6;
                    var words = l.Text.Length == 0 ? new string[0] : l.Text.Split(' ');
                    l.Ws = new double[words.Length]; l.We = new double[words.Length];
                    double span = Math.Max(0.6, (end - l.T) * 0.85), total = words.Sum(w => w.Length + 1.5);
                    double at = l.T;
                    for (int k = 0; k < words.Length; k++) { double d = span * (words[k].Length + 1.5) / Math.Max(1, total); l.Ws[k] = at; l.We[k] = at + d; at += d; }
                    var tb = new TextBlock { FontSize = 27, FontWeight = FontWeights.Bold, FontFamily = Ui.Display, TextWrapping = TextWrapping.Wrap, TextAlignment = TextAlignment.Center, Margin = new Thickness(10, 0, 10, 14), Foreground = Ui.Br(Ui.A(Ui.TEXT, 0x55)), Cursor = Cursors.Hand, RenderTransformOrigin = new Point(0.5, 0.5), RenderTransform = new ScaleTransform(1, 1) };
                    l.Runs = new List<Run>();
                    if (words.Length == 0) tb.Inlines.Add(new Run("♪"));
                    for (int k = 0; k < words.Length; k++) { var r = new Run(words[k]); l.Runs.Add(r); tb.Inlines.Add(r); if (k < words.Length - 1) tb.Inlines.Add(new Run(" ")); }
                    int idx = i;
                    tb.MouseLeftButtonUp += (s, e) => { P.Seek(Math.Max(0, (ly[idx].T - Offset()) / Ratio())); lyLast = -2; lyManual = DateTime.MinValue; };
                    l.View = tb; lyPanel.Children.Add(tb);
                }
                lyShift.BeginAnimation(TranslateTransform.YProperty, null); lyShift.Y = 160;
                lySrc.Text = "Текст: " + (J.S(res, "via").Length > 0 ? J.S(res, "via") : "LRCLIB") + " · подсветка по словам";
            }
            else if (plain.Length > 0)
            {
                var tb = Ui.Wrap(plain.Replace("\r", ""), 19, Ui.TEXT, true); tb.LineHeight = 30; tb.TextAlignment = TextAlignment.Center; lyPanel.Children.Add(tb);
                lyShift.BeginAnimation(TranslateTransform.YProperty, null); lyShift.Y = 20;
                lySrc.Text = "Синхронного текста нет — показан обычный (" + (ytm ? "YouTube Music" : J.S(res, "via").Length > 0 ? J.S(res, "via") : "LRCLIB") + "). Прокрутка колёсиком.";
            }
            else { LyMsg(res != null && J.B(res, "instrumental") ? "♪ Инструментал" : net ? "Нет связи с сервером текстов" : "Текст для этой песни не найден"); return; }
            AlignLyrics();
        }
        double Ratio() { double d = P.Dur; if (lyDur <= 0 || d <= 0) return 1; double k = lyDur / d; return k < .55 || k > 1.8 ? 1 : (lyTempo || Math.Abs(k - 1) > .04 ? k : 1); }
        double Offset() { var o = Store.Obj("offsets"); return P.Cur != null && o != null ? J.D(o, P.Cur.Key) : 0; }
        void PaintOffset() { var o = Offset(); lyOffText.Text = o == 0 ? "синхр." : (o > 0 ? "+" : "") + o.ToString("0.0").Replace('.', ',') + " с"; }
        void Nudge(double d)
        {
            if (P.Cur == null) return;
            var o = Store.Obj("offsets") ?? new Dictionary<string, object>();
            o[P.Cur.Key] = d == 0 ? 0 : Math.Round((Offset() + d) * 10) / 10; Store.Set("offsets", o); PaintOffset(); lyLast = -2;
        }
        static readonly Color dim = Ui.A(Ui.TEXT, 0x48), past = Ui.A(Ui.TEXT, 0x6E);
        void LyricsFrame(object sender, EventArgs e)
        {
            double nowS = lyClock.Elapsed.TotalSeconds; double dt = lyPrev < 0 ? 0 : Math.Min(0.1, nowS - lyPrev); lyPrev = nowS;
            if (!npOpen || npPane != "lyrics" || ly.Count == 0 || P.Cur == null) return;
            if (P.Playing) smooth += dt;
            if (Math.Abs(smooth - P.Time) > 0.3 || !P.Playing) smooth = P.Time;
            double t = smooth * Ratio() + Offset();
            int lo = 0, hi = ly.Count - 1, i = -1; double tl = t + 0.35;
            while (lo <= hi) { int m = (lo + hi) >> 1; if (ly[m].T <= tl) { i = m; lo = m + 1; } else hi = m - 1; }
            if (i != lyLast)
            {
                for (int k = 0; k < ly.Count; k++)
                {
                    var l = ly[k]; if (k == i) continue;
                    l.View.Foreground = Ui.Br(k < i ? past : dim);
                    foreach (var r in l.Runs) { r.ClearValue(TextElement.ForegroundProperty); r.Tag = null; }
                    ((ScaleTransform)l.View.RenderTransform).BeginAnimation(ScaleTransform.ScaleXProperty, new DoubleAnimation(1, TimeSpan.FromMilliseconds(300)));
                    ((ScaleTransform)l.View.RenderTransform).BeginAnimation(ScaleTransform.ScaleYProperty, new DoubleAnimation(1, TimeSpan.FromMilliseconds(300)));
                    l.View.Effect = null;
                }
                lyLast = i;
                if (i >= 0)
                {
                    var v = ly[i].View;
                    v.Foreground = Ui.Br(dim);
                    var grow = new DoubleAnimation(1.04, TimeSpan.FromMilliseconds(380)) { EasingFunction = new BackEase { Amplitude = 0.4, EasingMode = EasingMode.EaseOut } };
                    ((ScaleTransform)v.RenderTransform).BeginAnimation(ScaleTransform.ScaleXProperty, grow); ((ScaleTransform)v.RenderTransform).BeginAnimation(ScaleTransform.ScaleYProperty, grow);
                    if ((DateTime.Now - lyManual).TotalSeconds > 4)
                    {
                        var p = v.TranslatePoint(new Point(0, 0), lyPanel);
                        double target = ClampShift(lyBox.ActualHeight * 0.5 - p.Y - v.ActualHeight / 2);
                        lyShift.BeginAnimation(TranslateTransform.YProperty, new DoubleAnimation(target, TimeSpan.FromMilliseconds(650)) { EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut } });
                    }
                }
            }
            if (i < 0) return;
            var line = ly[i]; double tw = t + 0.12;
            for (int k = 0; k < line.Runs.Count && k < line.Ws.Length; k++)
            {
                double prog = tw >= line.We[k] ? 1 : tw <= line.Ws[k] ? 0 : (tw - line.Ws[k]) / (line.We[k] - line.Ws[k]);
                var run = line.Runs[k];
                var cur = run.Tag is double ? (double)run.Tag : -1;
                double q = Math.Round(prog * 40) / 40; if (q == cur) continue;
                run.Tag = q;
                if (q >= 1) run.Foreground = Ui.Br(Ui.TEXT);
                else if (q <= 0) run.ClearValue(TextElement.ForegroundProperty);
                else
                {
                    // the word fills from left to right
                    var b = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(1, 0) };
                    b.GradientStops.Add(new GradientStop(Ui.TEXT, 0)); b.GradientStops.Add(new GradientStop(Ui.TEXT, q)); b.GradientStops.Add(new GradientStop(dim, Math.Min(1, q + 0.08))); b.GradientStops.Add(new GradientStop(dim, 1));
                    b.Freeze(); run.Foreground = b;
                }
            }
        }
    }
}
