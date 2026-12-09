using System;
using System.Collections.Concurrent;
using System.IO;
using System.Text;
using System.Threading;

/// <summary>El mismo idioma que Enlace.java: tipo (1 byte), largo (4 bytes) y datos. Los archivos van en trozos.</summary>
class Enlace
{
    const int Trozo = 16 * 1024, Maximo = 4 * 1024 * 1024;
    readonly Stream canal;
    readonly object puerta = new object(), espera = new object();
    readonly BlockingCollection<string> archivos = new BlockingCollection<string>();
    readonly BlockingCollection<byte[]> mensajes = new BlockingCollection<byte[]>();
    string respuesta;
    volatile bool cerrado;

    public Action<string> Texto = delegate { };
    public static Action<byte[]> TapaCelular = delegate { }; // la tapa de lo que suena en el celular
    public Action<string, bool, int> Avance = delegate { };      // nombre, sale, porciento
    public Action<string, bool, string> Fin = delegate { };      // nombre, sale, error
    public Action Cerrado = delegate { };
    public string Carpeta;

    public Enlace(Stream s) { canal = s; }
    public bool Abierto { get { return !cerrado; } }

    public void Empezar()
    {
        Hilo(Leer);
        Hilo(delegate { foreach (string a in archivos.GetConsumingEnumerable()) Enviar(a); });
        Hilo(delegate
        {
            Thread.CurrentThread.Priority = ThreadPriority.Highest;
            foreach (byte[] m in mensajes.GetConsumingEnumerable())
                try { lock (puerta) { canal.Write(m, 0, m.Length); canal.Flush(); } } catch (Exception) { Cerrar(); }
        });
    }

    static void Hilo(ThreadStart t) { new Thread(t) { IsBackground = true }.Start(); }

    static byte[] Armar(char tipo, byte[] d, int n)
    {
        byte[] m = new byte[n + 5];
        m[0] = (byte)tipo;
        m[1] = (byte)(n >> 24); m[2] = (byte)(n >> 16); m[3] = (byte)(n >> 8); m[4] = (byte)n;
        Buffer.BlockCopy(d, 0, m, 5, n);
        return m;
    }

    void Mandar(char tipo, byte[] d, int n)
    {
        byte[] m = Armar(tipo, d, n);
        lock (puerta) { canal.Write(m, 0, m.Length); canal.Flush(); }
    }

    void Encolar(char tipo, string s)
    {
        byte[] b = Encoding.UTF8.GetBytes(s);
        try { mensajes.Add(Armar(tipo, b, b.Length)); } catch (InvalidOperationException) { } // ya se cerró
    }

    public void Decir(string s) { Encolar('T', s); }
    public void Arte(byte[] b) { try { mensajes.Add(Armar('A', b, b.Length)); } catch (InvalidOperationException) { } }
    /// <summary>Con el cursor en el celular, los archivos van en pedacitos para no hacerlo esperar.</summary>
    public volatile bool Cede;

    public void Archivo(string ruta)
    {
        try { archivos.Add(ruta); } catch (InvalidOperationException) { Fin(Path.GetFileName(ruta), true, "Se cortó la conexión"); }
    }

    void Enviar(string ruta)
    {
        string nombre = Path.GetFileName(ruta), error = null;
        try
        {
            if (cerrado) throw new IOException("Se cortó la conexión");
            using (FileStream f = new FileStream(ruta, FileMode.Open, FileAccess.Read, FileShare.ReadWrite))
            {
                lock (espera) respuesta = null;
                byte[] cabeza = Encoding.UTF8.GetBytes(f.Length + "\n" + nombre), b = new byte[Trozo];
                Mandar('B', cabeza, cabeza.Length);
                uint crc = 0xFFFFFFFF;
                long hecho = 0;
                int n, antes = -1;
                try
                {
                    while ((n = f.Read(b, 0, Cede ? 900 : b.Length)) > 0)
                    {
                        lock (espera) if (!string.IsNullOrEmpty(respuesta)) throw new IOException(respuesta);
                        crc = Crc(crc, b, n);
                        Mandar('D', b, n);
                        if (Cede) Thread.Sleep(12);
                        hecho += n;
                        int p = (int)Math.Min(99, hecho * 100 / Math.Max(1, f.Length));
                        if (p != antes) { antes = p; Avance(nombre, true, p); }
                    }
                }
                catch (IOException) { if (!cerrado) Encolar('X', ""); throw; }
                byte[] fin = Encoding.UTF8.GetBytes(hecho + " " + (crc ^ 0xFFFFFFFF));
                Mandar('E', fin, fin.Length);
            }
            lock (espera)
            {
                DateTime tope = DateTime.UtcNow.AddSeconds(60);
                while (respuesta == null && !cerrado)
                {
                    TimeSpan falta = tope - DateTime.UtcNow;
                    if (falta <= TimeSpan.Zero) throw new IOException("El celular no confirmó el archivo");
                    Monitor.Wait(espera, falta);
                }
                if (respuesta == null) throw new IOException("Se cortó la conexión");
                if (respuesta != "") throw new IOException(respuesta);
            }
        }
        catch (Exception e) { error = cerrado ? "Se cortó la conexión" : e.Message; }
        Fin(nombre, true, error);
    }

    byte[] Leer(int n)
    {
        byte[] b = new byte[n];
        for (int i = 0, k; i < n; i += k) if ((k = canal.Read(b, i, n - i)) <= 0) throw new EndOfStreamException();
        return b;
    }

    void Leer()
    {
        FileStream f = null;
        string nombre = "", parte = "";
        long total = 0, hecho = 0;
        uint crc = 0;
        int antes = -1;
        try
        {
            while (!cerrado)
            {
                byte[] c = Leer(5);
                int n = c[1] << 24 | c[2] << 16 | c[3] << 8 | c[4];
                if (n < 0 || n > Maximo) throw new IOException("mensaje inválido");
                byte[] d = Leer(n);
                switch ((char)c[0])
                {
                    case 'T': try { Texto(Encoding.UTF8.GetString(d)); } catch (Exception x) { System.Diagnostics.Debug.WriteLine(x); } break; // un mensaje que falla no corta la conexión
                    case 'A': TapaCelular(d); break;
                    case 'R': lock (espera) { respuesta = Encoding.UTF8.GetString(d); Monitor.PulseAll(espera); } break;
                    case 'B':
                        Soltar(ref f, parte);
                        string[] p = Encoding.UTF8.GetString(d).Split(new[] { '\n' }, 2);
                        total = long.Parse(p[0]);
                        nombre = Limpio(p[1]);
                        hecho = 0; crc = 0xFFFFFFFF; antes = -1;
                        try
                        {
                            Directory.CreateDirectory(Carpeta);
                            if (new DriveInfo(Path.GetPathRoot(Carpeta)).AvailableFreeSpace < total + 50L * 1048576) throw new IOException("No hay espacio suficiente en la PC");
                            parte = Path.Combine(Carpeta, Guid.NewGuid().ToString("N") + ".parte");
                            f = new FileStream(parte, FileMode.CreateNew);
                        }
                        catch (Exception e) { Rechazar(nombre, e); }
                        break;
                    case 'D':
                        if (f == null) break;
                        try
                        {
                            f.Write(d, 0, n);
                            crc = Crc(crc, d, n);
                            hecho += n;
                            int q = (int)Math.Min(99, hecho * 100 / Math.Max(1, total));
                            if (q != antes) { antes = q; Avance(nombre, false, q); }
                        }
                        catch (IOException e) { Soltar(ref f, parte); Rechazar(nombre, e); }
                        break;
                    case 'E':
                        if (f == null) break;
                        try
                        {
                            if (Encoding.UTF8.GetString(d) != hecho + " " + (crc ^ 0xFFFFFFFF)) throw new IOException("El archivo llegó dañado");
                            f.Close();
                            File.Move(parte, nombre.StartsWith(Respaldo.Prefijo) ? Libre(Respaldo.Destino(nombre)) : Libre(Path.Combine(Carpeta, nombre)));
                            f = null;
                            Encolar('R', "");
                            Fin(nombre, false, null);
                        }
                        catch (Exception e) { Soltar(ref f, parte); Rechazar(nombre, e); }
                        break;
                    case 'X':
                        if (f != null) Fin(nombre, false, "Se canceló el envío");
                        Soltar(ref f, parte);
                        break;
                }
            }
        }
        catch (Exception) { } // se cortó la conexión
        if (f != null) Fin(nombre, false, "Se cortó la conexión");
        Soltar(ref f, parte);
        Cerrar();
    }

    void Rechazar(string nombre, Exception e) { Encolar('R', e.Message); Fin(nombre, false, e.Message); }

    static void Soltar(ref FileStream f, string parte)
    {
        if (f == null) return;
        f.Close();
        f = null;
        try { File.Delete(parte); } catch (IOException) { }
    }

    static string Libre(string r)
    {
        string d = Path.GetDirectoryName(r), b = Path.GetFileNameWithoutExtension(r), x = Path.GetExtension(r);
        for (int i = 2; File.Exists(r); i++) r = Path.Combine(d, b + " " + i + x);
        return r;
    }

    /// <summary>El nombre llega de afuera: nunca puede elegir carpeta.</summary>
    static string Limpio(string n)
    {
        foreach (char c in Path.GetInvalidFileNameChars()) n = n.Replace(c, '_');
        n = n.Trim().Trim('.');
        if (n.Length > 120) n = n.Substring(n.Length - 120);
        if (n == "" || System.Text.RegularExpressions.Regex.IsMatch(n, @"^(con|prn|aux|nul|com\d|lpt\d)(\.|$)", System.Text.RegularExpressions.RegexOptions.IgnoreCase)) n = "archivo " + n;
        return n;
    }

    static readonly uint[] tabla = Tabla();
    static uint[] Tabla()
    {
        uint[] t = new uint[256];
        for (uint i = 0; i < 256; i++) { uint c = i; for (int k = 0; k < 8; k++) c = (c & 1) != 0 ? 0xEDB88320 ^ c >> 1 : c >> 1; t[i] = c; }
        return t;
    }
    static uint Crc(uint c, byte[] b, int n) { for (int i = 0; i < n; i++) c = tabla[(c ^ b[i]) & 255] ^ c >> 8; return c; }

    public void Cerrar()
    {
        lock (this) { if (cerrado) return; cerrado = true; }
        lock (espera) Monitor.PulseAll(espera);
        archivos.CompleteAdding();
        mensajes.CompleteAdding();
        try { canal.Close(); } catch (Exception) { }
        Cerrado();
    }
}
