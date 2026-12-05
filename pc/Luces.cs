using System;
using System.IO;
using System.Runtime.InteropServices;
using System.Threading;
using Microsoft.Win32.SafeHandles;

/// <summary>
/// Teclados RGB con controlador EVision/Sonix, que usan muchas marcas. Se les habla directo por USB, sin otro programa.
/// El teclado recuerda su luz, así que se escribe solo cuando cambia el color y nunca en fundidos.
/// </summary>
sealed class Teclado : IDisposable
{
    [StructLayout(LayoutKind.Sequential)] struct Datos { public int tam; public Guid clase; public int marcas; public IntPtr r; }
    [StructLayout(LayoutKind.Sequential)] struct Caps
    {
        public ushort uso, pagina, entra, sale, rasgo;
        [MarshalAs(UnmanagedType.ByValArray, SizeConst = 27)] public ushort[] resto;
    }
    [DllImport("hid.dll")] static extern void HidD_GetHidGuid(out Guid g);
    [DllImport("hid.dll")] static extern bool HidD_GetPreparsedData(SafeFileHandle h, out IntPtr p);
    [DllImport("hid.dll")] static extern bool HidD_FreePreparsedData(IntPtr p);
    [DllImport("hid.dll")] static extern int HidP_GetCaps(IntPtr p, out Caps c);
    [DllImport("setupapi.dll", CharSet = CharSet.Unicode)] static extern IntPtr SetupDiGetClassDevs(ref Guid g, IntPtr e, IntPtr v, int marcas);
    [DllImport("setupapi.dll")] static extern bool SetupDiEnumDeviceInterfaces(IntPtr h, IntPtr d, ref Guid g, int i, ref Datos s);
    [DllImport("setupapi.dll", CharSet = CharSet.Unicode)] static extern bool SetupDiGetDeviceInterfaceDetail(IntPtr h, ref Datos s, IntPtr d, int n, out int falta, IntPtr x);
    [DllImport("setupapi.dll")] static extern bool SetupDiDestroyDeviceInfoList(IntPtr h);
    [DllImport("kernel32.dll", CharSet = CharSet.Unicode)] static extern SafeFileHandle CreateFile(string n, uint acceso, uint comparte, IntPtr s, uint modo, uint marcas, IntPtr t);

    static readonly System.Text.RegularExpressions.Regex Conocidos = new System.Text.RegularExpressions.Regex(@"vid_(0c45&pid_(5004|5104|5204|652f|7672|7698|8520)|320f&pid_(5000|502a|505b|5064|5078|5084))&mi_01", System.Text.RegularExpressions.RegexOptions.IgnoreCase);
    readonly FileStream canal;

    Teclado(SafeFileHandle h) { canal = new FileStream(h, FileAccess.ReadWrite, 64, true); }

    /// <summary>El teclado conectado, o null si no hay ninguno compatible.</summary>
    public static Teclado Buscar()
    {
        Guid g;
        HidD_GetHidGuid(out g);
        IntPtr l = SetupDiGetClassDevs(ref g, IntPtr.Zero, IntPtr.Zero, 0x12);
        try
        {
            Datos d = new Datos();
            d.tam = Marshal.SizeOf(d);
            for (int i = 0; SetupDiEnumDeviceInterfaces(l, IntPtr.Zero, ref g, i, ref d); i++)
            {
                int n;
                SetupDiGetDeviceInterfaceDetail(l, ref d, IntPtr.Zero, 0, out n, IntPtr.Zero);
                IntPtr m = Marshal.AllocHGlobal(n);
                Marshal.WriteInt32(m, IntPtr.Size == 8 ? 8 : 6);
                string ruta = SetupDiGetDeviceInterfaceDetail(l, ref d, m, n, out n, IntPtr.Zero) ? Marshal.PtrToStringUni(new IntPtr(m.ToInt64() + 4)) : "";
                Marshal.FreeHGlobal(m);
                if (!Conocidos.IsMatch(ruta)) continue;
                SafeFileHandle h = CreateFile(ruta, 0xC0000000, 3, IntPtr.Zero, 3, 0x40000000, IntPtr.Zero);
                if (h.IsInvalid) continue; // las partes que usa Windows para escribir no se pueden abrir
                IntPtr p;
                Caps c = new Caps();
                if (HidD_GetPreparsedData(h, out p)) { HidP_GetCaps(p, out c); HidD_FreePreparsedData(p); }
                if (c.pagina == 0xFF1C && c.sale == 64) return new Teclado(h);
                h.Close();
            }
        }
        finally { SetupDiDestroyDeviceInfoList(l); }
        return null;
    }

    byte[] Mandar(byte orden, byte lugar, byte largo, byte[] datos)
    {
        byte[] b = new byte[64], r = new byte[64];
        b[0] = 4;
        b[3] = orden;
        b[4] = largo;
        b[5] = lugar;
        if (datos != null) Array.Copy(datos, 0, b, 8, datos.Length);
        int suma = 0;
        for (int i = 3; i < 64; i++) suma += b[i];
        b[1] = (byte)suma;
        b[2] = (byte)(suma >> 8);
        IAsyncResult e = canal.BeginWrite(b, 0, 64, null, null);
        if (!e.AsyncWaitHandle.WaitOne(1000)) throw new IOException("El teclado no responde");
        canal.EndWrite(e);
        IAsyncResult l = canal.BeginRead(r, 0, 64, null, null);
        if (!l.AsyncWaitHandle.WaitOne(1000)) throw new IOException("El teclado no responde");
        canal.EndRead(l);
        return r;
    }

    /// <summary>Modo, brillo, velocidad, dirección, color al azar y rojo, verde, azul.</summary>
    /// <summary>El byte 0 dice qué perfil está activo; cada perfil guarda su luz desde 1 + perfil * 64.</summary>
    byte Lugar()
    {
        int p = Mandar(5, 0, 1, null)[8];
        return (byte)(1 + (p > 2 ? 0 : p) * 0x40);
    }

    public byte[] Leer()
    {
        Mandar(1, 0, 0, null);
        byte[] r = Mandar(5, Lugar(), 8, null), s = new byte[8];
        Mandar(2, 0, 0, null);
        Array.Copy(r, 8, s, 0, 8);
        return s;
    }

    public void Poner(byte[] luz)
    {
        Mandar(1, 0, 0, null);
        Mandar(6, Lugar(), 8, luz);
        Mandar(2, 0, 0, null);
    }

    /// <summary>Solo para arreglar el número de perfil.</summary>
    public void Perfil(byte p)
    {
        Mandar(1, 0, 0, null);
        Mandar(6, 0, 1, new[] { p });
        Mandar(2, 0, 0, null);
    }

    public void Dispose() { canal.Close(); }
}

/// <summary>Lleva al teclado el color de Calex Desk y guarda la luz original para devolverla.</summary>
static class Luces
{
    static readonly AutoResetEvent timbre = new AutoResetEvent(false);
    static readonly object llave = new object();
    static volatile string color = "";
    static string puesto = "";
    static bool anda;
    static string momento = "";
    static DateTime hasta;

    /// <summary>Un color por un rato, por ejemplo al llegar una notificación. Después vuelve el de la música.</summary>
    public static void Momento(string c, int ms)
    {
        momento = c;
        hasta = DateTime.Now.AddMilliseconds(ms);
        timbre.Set();
    }

    /// <summary>Lo que se ve ahora: un aviso, una llamada o la música. De noche, con menos brillo.</summary>
    static string Ahora(string c, out byte brillo)
    {
        int h = DateTime.Now.Hour;
        brillo = (byte)(h >= 23 || h < 7 ? 1 : 4);
        if (c == "") return c;
        if (DateTime.Now < hasta) return momento;
        try { if (Actividad.Llamada()) return "FF1E1E"; } catch (Exception) { }
        return c;
    }

    /// <summary>RRGGBB, o vacío si se fue el celular.</summary>
    public static void Color(string c)
    {
        if (c != "" && !System.Text.RegularExpressions.Regex.IsMatch(c, "^[0-9A-F]{6}$")) return;
        color = c;
        timbre.Set();
    }

    public static void Revisar()
    {
        lock (timbre) if (!anda) { anda = true; new Thread(Seguir) { IsBackground = true }.Start(); }
        timbre.Set();
    }

    static void Seguir()
    {
        while (true)
        {
            bool llamaron = timbre.WaitOne(3000); // cada tanto mira si hay una llamada o si se hizo de noche
            if (llamaron && color == "" && Opciones.Si("luces")) timbre.WaitOne(8000); // un corte breve del Bluetooth no cambia nada
            for (int i = 0; i < 3 && !Aplicar(color); i++) Thread.Sleep(3000);
            Thread.Sleep(DateTime.Now < hasta ? 200 : 1000);
        }
    }

    static bool Aplicar(string c)
    {
        try
        {
            lock (llave)
            {
                if (!Opciones.Si("luces")) c = "";
                byte brillo;
                c = Ahora(c, out brillo);
                string clave = c == "" ? "" : c + brillo;
                string antes = Opciones.Dato("luzAntes", "");
                if (clave == puesto && (c != "" || antes == "")) return true;
                using (Teclado t = Teclado.Buscar())
                {
                    if (t == null) return false;
                    if (c == "")
                    {
                        t.Poner(Convert.FromBase64String(antes));
                        Opciones.Guardar("luzAntes", "");
                    }
                    else
                    {
                        if (antes == "") Opciones.Guardar("luzAntes", Convert.ToBase64String(t.Leer()));
                        byte[] v = Vivo(Convert.ToInt32(c, 16));
                        t.Poner(new byte[] { 6, brillo, 3, 0, 0, v[0], v[1], v[2] });
                    }
                    puesto = clave;
                }
            }
            return true;
        }
        catch (Exception) { return false; } // se desenchufó o lo está usando otro programa
    }

    /// <summary>En la pantalla el color es suave para poder leer; en las luces ese mismo tono se vería casi blanco.</summary>
    public static byte[] Vivo(int c)
    {
        double r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255, max = Math.Max(r, Math.Max(g, b)), min = Math.Min(r, Math.Min(g, b));
        if (max == 0) return new byte[3];
        double s = (max - min) / max, nueva = s < 0.06 ? 0 : s < 0.2 ? s * 3 : Math.Min(1, s + 0.45), k = s == 0 ? 0 : nueva / s;
        Func<double, byte> f = delegate(double x) { return (byte)Math.Max(0, Math.Min(255, Math.Round(255 - (max - x) / max * k * 255))); };
        return new[] { f(r), f(g), f(b) };
    }

    /// <summary>Al salir, el teclado queda como estaba.</summary>
    public static void Devolver()
    {
        Thread t = new Thread(delegate() { Aplicar(""); }) { IsBackground = true };
        t.Start();
        t.Join(1500);
    }
}
