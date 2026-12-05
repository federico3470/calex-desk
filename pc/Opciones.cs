using System;
using System.Collections.Generic;
using System.IO;
using System.Reflection;
using Microsoft.Win32;

/// <summary>Lo que se elige en Configuración. Se guarda en un archivo de texto, una opción por línea.</summary>
static class Opciones
{
    const string Arranque = @"Software\Microsoft\Windows\CurrentVersion\Run";
    static readonly string Archivo = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "CalexDesk", "opciones.txt");
    static readonly Dictionary<string, string> todas = Leer();

    static Dictionary<string, string> Leer()
    {
        Dictionary<string, string> d = new Dictionary<string, string>();
        try
        {
            foreach (string l in File.ReadAllLines(Archivo)) { int i = l.IndexOf('='); if (i > 0) d[l.Substring(0, i)] = l.Substring(i + 1); }
        }
        catch (IOException) { } // todavía no se guardó nada
        return d;
    }

    public static string Dato(string clave, string comun) { lock (todas) { string s; return todas.TryGetValue(clave, out s) ? s : comun; } }

    public static void Guardar(string clave, string valor)
    {
        lock (todas)
        {
            todas[clave] = valor;
            List<string> l = new List<string>();
            foreach (KeyValuePair<string, string> p in todas) l.Add(p.Key + "=" + p.Value);
            Directory.CreateDirectory(Path.GetDirectoryName(Archivo));
            File.WriteAllLines(Archivo, l);
        }
    }

    public static bool Si(string clave)
    {
        if (clave == "arranque") using (RegistryKey k = Registry.CurrentUser.OpenSubKey(Arranque)) return k != null && k.GetValue("CalexDesk") != null;
        return Dato(clave, clave == "fondo" || clave == "luces" ? "0" : "1") == "1";
    }

    public static void Poner(string clave, bool si)
    {
        if (clave != "arranque") { Guardar(clave, si ? "1" : "0"); return; }
        using (RegistryKey k = Registry.CurrentUser.CreateSubKey(Arranque))
            if (si) k.SetValue("CalexDesk", "\"" + Assembly.GetExecutingAssembly().Location + "\" -oculta"); else k.DeleteValue("CalexDesk", false);
    }
}
