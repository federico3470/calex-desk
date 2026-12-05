using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using Microsoft.Win32;

/// <summary>Qué está haciendo la persona en la PC, para que el robot acompañe: un juego o una llamada. No guarda ni manda nombres.</summary>
static class Actividad
{
    [DllImport("user32.dll")] static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll")] static extern uint GetWindowThreadProcessId(IntPtr h, out uint p);
    [DllImport("kernel32.dll")] static extern IntPtr OpenProcess(uint permiso, bool hereda, uint p);
    [DllImport("kernel32.dll")] static extern bool CloseHandle(IntPtr h);
    [DllImport("kernel32.dll", CharSet = CharSet.Unicode)] static extern bool QueryFullProcessImageName(IntPtr h, uint marcas, StringBuilder s, ref int n);
    [DllImport("kernel32.dll")] static extern ulong GetTickCount64();
    [DllImport("shell32.dll")] static extern int SHQueryUserNotificationState(out int estado);

    static readonly Regex DeLlamadas = new Regex(@"^(discord|vesktop|ms-?teams|zoom|whatsapp|telegram|skype|slack|webex|chrome|msedge|firefox|brave|opera)", RegexOptions.IgnoreCase);
    static readonly Regex Paquetes = new Regex(@"whatsapp|teams|zoom|skype|telegram|discord", RegexOptions.IgnoreCase);
    static readonly Regex Carpetas = new Regex(@"\\(steamapps\\common|riot games|epic games|xboxgames)\\", RegexOptions.IgnoreCase);
    static readonly Regex NoEsJuego = new Regex(@"studio|launch|wallpaper|javaw?\.exe|riotclient|client ?services", RegexOptions.IgnoreCase);

    static HashSet<string> rutas = new HashSet<string>(StringComparer.OrdinalIgnoreCase), nombres = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
    static DateTime leidas = DateTime.MinValue;
    static uint juego;
    static string rutaJuego = "";

    static string Ruta(uint p)
    {
        IntPtr h = OpenProcess(0x1000, false, p);
        if (h == IntPtr.Zero) return "";
        StringBuilder s = new StringBuilder(1024);
        int n = s.Capacity;
        bool ok = QueryFullProcessImageName(h, 0, s, ref n);
        CloseHandle(h);
        return ok ? s.ToString() : "";
    }

    /// <summary>Windows anota los juegos que reconoce. La carpeta cambia con cada versión de algunos, así que también vale el nombre.</summary>
    static void LeerJuegos()
    {
        if ((DateTime.UtcNow - leidas).TotalMinutes < 5) return;
        leidas = DateTime.UtcNow;
        using (RegistryKey k = Registry.CurrentUser.OpenSubKey(@"System\GameConfigStore\Children"))
        {
            if (k == null) return;
            foreach (string n in k.GetSubKeyNames())
                using (RegistryKey j = k.OpenSubKey(n))
                {
                    string r = j == null ? null : j.GetValue("MatchedExeFullPath") as string;
                    if (string.IsNullOrEmpty(r)) continue;
                    rutas.Add(r);
                    nombres.Add(r.Substring(r.LastIndexOf('\\') + 1));
                }
        }
    }

    public static bool EsJuego(string ruta)
    {
        if (ruta == "") return false;
        LeerJuegos();
        string nombre = ruta.Substring(ruta.LastIndexOf('\\') + 1);
        if (NoEsJuego.IsMatch(nombre)) return Regex.IsMatch(nombre, @"^javaw?\.exe$", RegexOptions.IgnoreCase) && rutas.Contains(ruta); // Minecraft usa Java
        return rutas.Contains(ruta) || nombres.Contains(nombre) || (Carpetas.IsMatch(ruta) && !NoEsJuego.IsMatch(ruta.Substring(ruta.IndexOf('\\') + 1)));
    }

    /// <summary>Sigue en juego aunque se pase un momento a otra ventana, hasta que el juego se cierre.</summary>
    public static bool Juego()
    {
        uint p;
        GetWindowThreadProcessId(GetForegroundWindow(), out p);
        if (p != 0 && p != juego)
        {
            string r = Ruta(p);
            int estado;
            if (EsJuego(r) || (r != "" && SHQueryUserNotificationState(out estado) == 0 && estado == 3)) { juego = p; rutaJuego = r; }
        }
        if (juego != 0 && Ruta(juego) != rutaJuego) juego = 0;
        return juego != 0;
    }

    /// <summary>Hay una llamada si un programa de llamadas o un navegador tiene el micrófono abierto ahora.</summary>
    public static bool Llamada()
    {
        long prendida = DateTime.UtcNow.AddMilliseconds(-(double)GetTickCount64()).ToFileTimeUtc(); // lo anterior quedó mal cerrado
        const string K = @"Software\Microsoft\Windows\CurrentVersion\CapabilityAccessManager\ConsentStore\microphone";
        return EnUso(K + @"\NonPackaged", DeLlamadas, prendida) || EnUso(K, Paquetes, prendida);
    }

    static bool EnUso(string clave, Regex cuales, long desde)
    {
        using (RegistryKey k = Registry.CurrentUser.OpenSubKey(clave))
        {
            if (k == null) return false;
            foreach (string n in k.GetSubKeyNames())
            {
                if (!cuales.IsMatch(n.Substring(n.LastIndexOf('#') + 1))) continue;
                using (RegistryKey a = k.OpenSubKey(n))
                {
                    object fin = a == null ? null : a.GetValue("LastUsedTimeStop"), ini = a == null ? null : a.GetValue("LastUsedTimeStart");
                    if (fin is long && ini is long && (long)fin == 0 && (long)ini > desde) return true;
                }
            }
        }
        return false;
    }
}

/// <summary>Lo que se le puede pedir a la PC con la voz. Es una lista cerrada: desde el celular no se puede ejecutar otra cosa.</summary>
static class Pedidos
{
    [DllImport("user32.dll")] static extern bool LockWorkStation();
    [DllImport("user32.dll")] static extern void keybd_event(byte vk, byte scan, uint marcas, UIntPtr extra);

    [DllImport("powrprof.dll")] static extern bool SetSuspendState(bool hibernar, bool forzar, bool sinDespertar);

    /// <summary>Con unos segundos de margen, así el celular llega a recibir la respuesta.</summary>
    static void Apagar(string como)
    {
        Process.Start(new ProcessStartInfo("shutdown", como + " /t 4") { UseShellExecute = false, CreateNoWindow = true });
    }

        static void Pulsar(byte vk, int veces)
    {
        for (int i = 0; i < veces; i++) { keybd_event(vk, 0, 1, UIntPtr.Zero); keybd_event(vk, 0, 3, UIntPtr.Zero); }
    }

    /// <summary>Devuelve lo que hizo, para que el celular lo cuente. Vacío si no conoce el pedido.</summary>
    public static string Hacer(string que)
    {
        try
        {
            switch (que)
            {
                case "bloquear": return LockWorkStation() ? "PC bloqueada" : "Windows no dejó bloquear la PC";
                case "subir": Pulsar(0xAF, 5); return "Subí el volumen de la PC";
                case "bajar": Pulsar(0xAE, 5); return "Bajé el volumen de la PC";
                case "silencio": Pulsar(0xAD, 1); return "Cambié el silencio de la PC";
                case "youtube": Process.Start("https://www.youtube.com"); return "Abrí YouTube en la PC";
                case "spotify":
                    try { Process.Start("spotify:"); } catch (Exception) { Process.Start("https://open.spotify.com"); }
                    return "Abrí Spotify en la PC";
                case "captura": return Captura();
                case "suspender": new Thread(delegate() { Thread.Sleep(1500); SetSuspendState(false, false, false); }) { IsBackground = true }.Start(); return "Suspendiendo la PC";
                case "reiniciar": Apagar("/r"); return "Reiniciando la PC";
                case "apagar": Apagar("/s"); return "Apagando la PC";
            }
        }
        catch (Exception) { return "La PC no pudo hacerlo"; }
        return "";
    }

    static string Captura()
    {
        Rectangle r = System.Windows.Forms.SystemInformation.VirtualScreen;
        string d = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyPictures), "Calex");
        Directory.CreateDirectory(d);
        using (Bitmap b = new Bitmap(r.Width, r.Height))
        {
            using (Graphics g = Graphics.FromImage(b)) g.CopyFromScreen(r.Location, Point.Empty, r.Size);
            b.Save(Path.Combine(d, "Captura " + DateTime.Now.ToString("yyyy-MM-dd HH.mm.ss") + ".png"), System.Drawing.Imaging.ImageFormat.Png);
        }
        return "Captura guardada en Imágenes/Calex de la PC";
    }
}
