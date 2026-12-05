using System;
using System.IO;
using System.Net;
using System.Reflection;
using System.Text.RegularExpressions;

/// <summary>Busca la última versión publicada en GitHub y reemplaza este programa por ella.</summary>
static class Novedad
{
    const string Publicadas = "https://github.com/federico3470/calex-desk/releases/";
    static string Yo { get { return Assembly.GetExecutingAssembly().Location; } }
    static string Vieja { get { return Yo + ".anterior"; } }

    public static Version Actual { get { Version v = Assembly.GetExecutingAssembly().GetName().Version; return new Version(v.Major, v.Minor); } }

    /// <summary>La última publicada. «latest» redirige a su etiqueta, sin el límite de consultas que tiene la API.</summary>
    public static Version Ultima()
    {
        ServicePointManager.SecurityProtocol |= (SecurityProtocolType)3072; // TLS 1.2
        HttpWebRequest q = (HttpWebRequest)WebRequest.Create(Publicadas + "latest");
        q.Method = "HEAD";
        q.AllowAutoRedirect = false;
        q.UserAgent = "CalexDesk";
        q.Timeout = 15000;
        using (WebResponse r = q.GetResponse())
        {
            Match m = Regex.Match(r.Headers["Location"] ?? "", @"/tag/v(\d+\.\d+)$");
            if (!m.Success) throw new IOException("GitHub no informó la última versión");
            return new Version(m.Groups[1].Value);
        }
    }

    /// <summary>Baja esa versión al lado de este programa y ocupa su lugar. Si algo falla, queda la que estaba.</summary>
    public static void Instalar(Version v, Action<int> avance)
    {
        string nueva = Yo + ".nueva";
        try
        {
            HttpWebRequest q = (HttpWebRequest)WebRequest.Create(Publicadas + "download/v" + v + "/CalexDesk-PC.exe");
            q.UserAgent = "CalexDesk";
            q.Timeout = q.ReadWriteTimeout = 30000;
            using (WebResponse r = q.GetResponse())
            using (Stream s = r.GetResponseStream())
            using (FileStream f = File.Create(nueva))
            {
                byte[] b = new byte[32768];
                int n;
                while ((n = s.Read(b, 0, b.Length)) > 0)
                {
                    f.Write(b, 0, n);
                    if (r.ContentLength > 0) avance((int)(f.Length * 100 / r.ContentLength));
                }
                if (r.ContentLength > 0 && f.Length != r.ContentLength) throw new IOException("La descarga se cortó");
            }
            AssemblyName a = AssemblyName.GetAssemblyName(nueva);
            if (a.Name != "CalexDesk-PC" || a.Version.Major != v.Major || a.Version.Minor != v.Minor) throw new IOException("El archivo descargado no es la versión " + v);
            File.Delete(Vieja);
            File.Move(Yo, Vieja); // Windows deja renombrar un programa abierto, pero no borrarlo
            try { File.Move(nueva, Yo); } catch (Exception) { File.Move(Vieja, Yo); throw; }
        }
        finally { try { File.Delete(nueva); } catch (Exception) { } }
    }

    /// <summary>Borra la versión anterior, que ya se cerró.</summary>
    public static void Limpiar() { try { File.Delete(Vieja); } catch (Exception) { } }
}
