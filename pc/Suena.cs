using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.Globalization;
using System.IO;
using System.Text;
using System.Threading;
using Windows.Foundation;
using Windows.Media.Control;
using Windows.Storage.Streams;

/// <summary>Lo que suena en la PC (Spotify, YouTube en el navegador, VLC…), según Windows. El celular lo muestra y lo maneja.</summary>
class Suena
{
    GlobalSystemMediaTransportControlsSessionManager mano;
    volatile GlobalSystemMediaTransportControlsSession actual;

    static T Esperar<T>(IAsyncOperation<T> o)
    {
        for (int i = 0; i < 400 && o.Status == AsyncStatus.Started; i++) Thread.Sleep(10);
        if (o.Status != AsyncStatus.Completed) throw new TimeoutException();
        return o.GetResults();
    }

    static string T(string s)
    {
        StringBuilder b = new StringBuilder("\"");
        foreach (char c in s ?? "") if (c == '"' || c == '\\') b.Append('\\').Append(c); else if (c >= ' ') b.Append(c);
        return b.Append('"').ToString();
    }

    static string App(string id)
    {
        string s = (id ?? "").ToLowerInvariant();
        string[] n = { "spotify", "Spotify", "chrome", "Chrome", "msedge", "Edge", "firefox", "Firefox", "308046b0af4a39cb", "Firefox", "brave", "Brave", "opera", "Opera", "vlc", "VLC", "applemusic", "Apple Music", "zunemusic", "Reproductor multimedia" };
        for (int i = 0; i < n.Length; i += 2) if (s.Contains(n[i])) return n[i + 1];
        return "";
    }

    GlobalSystemMediaTransportControlsSession Elegir()
    {
        foreach (GlobalSystemMediaTransportControlsSession s in mano.GetSessions())
            if (s.GetPlaybackInfo().PlaybackStatus == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Playing) return s;
        return mano.GetCurrentSession();
    }

    /// <summary>Estado en el formato que entiende el celular, y la clave de la canción para saber si cambió.</summary>
    public string Leer(out string clave, out IRandomAccessStreamReference tapa)
    {
        clave = "";
        tapa = null;
        if (mano == null) mano = Esperar(GlobalSystemMediaTransportControlsSessionManager.RequestAsync());
        GlobalSystemMediaTransportControlsSession s = actual = Elegir();
        GlobalSystemMediaTransportControlsSessionMediaProperties p = s == null ? null : Esperar(s.TryGetMediaPropertiesAsync());
        if (p == null || string.IsNullOrWhiteSpace(p.Title)) return "{\"t\":\"musicaPc\"}";
        clave = p.Title + "\n" + p.Artist;
        tapa = p.Thumbnail;
        bool suena = s.GetPlaybackInfo().PlaybackStatus == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Playing;
        GlobalSystemMediaTransportControlsSessionTimelineProperties t = s.GetTimelineProperties();
        double dur = (t.EndTime - t.StartTime).TotalMilliseconds, pos = t.Position.TotalMilliseconds;
        if (suena && t.LastUpdatedTime.Year > 2000) pos += Math.Max(0, (DateTimeOffset.UtcNow - t.LastUpdatedTime).TotalMilliseconds);
        if (dur > 0) pos = Math.Min(pos, dur);
        return "{\"t\":\"musicaPc\",\"equipo\":\"la PC\",\"titulo\":" + T(p.Title) + ",\"artista\":" + T(p.Artist) + ",\"app\":" + T(App(s.SourceAppUserModelId)) + ",\"suena\":" + (suena ? "true" : "false")
            + ",\"pos\":" + ((long)pos).ToString(CultureInfo.InvariantCulture) + ",\"dur\":" + ((long)Math.Max(0, dur)).ToString(CultureInfo.InvariantCulture) + "}";
    }

    public static byte[] Tapa(IRandomAccessStreamReference r)
    {
        if (r == null) return new byte[0];
        IRandomAccessStreamWithContentType s = Esperar(r.OpenReadAsync());
        using (DataReader d = new DataReader(s.GetInputStreamAt(0)))
        {
            uint n = (uint)Math.Min(8000000UL, s.Size);
            DataReaderLoadOperation o = d.LoadAsync(n);
            for (int i = 0; i < 400 && o.Status == AsyncStatus.Started; i++) Thread.Sleep(10);
            byte[] b = new byte[o.GetResults()];
            d.ReadBytes(b);
            using (Image g = Image.FromStream(new MemoryStream(b)))
            {
                float k = Math.Min(1, 640f / Math.Max(g.Width, g.Height));
                using (Bitmap m = new Bitmap(Math.Max(1, (int)(g.Width * k)), Math.Max(1, (int)(g.Height * k)), PixelFormat.Format24bppRgb))
                using (Graphics q = Graphics.FromImage(m))
                using (MemoryStream sale = new MemoryStream())
                {
                    q.InterpolationMode = InterpolationMode.HighQualityBicubic;
                    q.DrawImage(g, 0, 0, m.Width, m.Height);
                    m.Save(sale, ImageFormat.Jpeg);
                    return sale.ToArray();
                }
            }
        }
    }

    public void Seguir(Func<Enlace> enlace)
    {
        Enlace antes = null;
        string dicho = "", cancion = "", conTapa = "";
        DateTime cuando = DateTime.MinValue;
        int intentos = 0;
        while (true)
        {
            Thread.Sleep(700);
            Enlace e = enlace();
            if (e == null) continue;
            if (e != antes) { antes = e; dicho = cancion = conTapa = ""; }
            try
            {
                string clave;
                IRandomAccessStreamReference tapa;
                string m = Leer(out clave, out tapa), fijo = m.Contains("\"pos\"") ? m.Remove(m.IndexOf("\"pos\"")) : m;
                // se manda al cambiar algo, y cada 5 segundos para corregir el avance
                if (fijo != dicho || (clave != "" && (DateTime.UtcNow - cuando).TotalSeconds > 5)) { e.Decir(m); dicho = fijo; cuando = DateTime.UtcNow; }
                if (clave != cancion) { cancion = clave; intentos = 0; e.Arte(new byte[0]); }
                if (clave != "" && conTapa != clave && intentos++ < 6) // la tapa a veces aparece un rato después que el título
                {
                    byte[] b = Tapa(tapa);
                    if (b.Length > 0) { e.Arte(b); conTapa = clave; }
                }
            }
            catch (Exception) { mano = null; } // se cerró el reproductor justo en ese momento
        }
    }

    public void Orden(string o)
    {
        GlobalSystemMediaTransportControlsSession s = actual;
        if (s == null) return;
        string[] p = o.Split(' ');
        long ms;
        try
        {
            if (p[0] == "play") s.TryPlayAsync();
            else if (p[0] == "pausa") s.TryPauseAsync();
            else if (p[0] == "sigue") s.TrySkipNextAsync();
            else if (p[0] == "antes") s.TrySkipPreviousAsync();
            else if (p[0] == "ir" && p.Length > 1 && long.TryParse(p[1], out ms)) s.TryChangePlaybackPositionAsync(ms * 10000);
        }
        catch (Exception) { } // ese reproductor no acepta la orden
    }
}
