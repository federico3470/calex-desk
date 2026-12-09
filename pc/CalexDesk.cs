using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Interop;
using System.Windows.Markup;
using System.Windows.Media;
using Microsoft.Win32;

[assembly: AssemblyTitle("Calex Desk")]
[assembly: AssemblyProduct("Calex Desk")]
[assembly: AssemblyVersion("1.23.0.0")]

// ---------- Bluetooth ----------

class Telefono { public string Nombre; public ulong Direccion; public override string ToString() { return Nombre; } }

/// <summary>Dirección de un servicio Bluetooth: Windows busca el canal a partir de la clave.</summary>
class PuntoBt : EndPoint
{
    static readonly Guid Clave = new Guid("7b0e4c52-6a1d-4c0e-9d0f-ca1e0de50001");
    readonly ulong direccion;
    public PuntoBt(ulong d) { direccion = d; }
    public override AddressFamily AddressFamily { get { return (AddressFamily)32; } }
    public override EndPoint Create(SocketAddress s) { return new PuntoBt(direccion); }
    public override SocketAddress Serialize()
    {
        SocketAddress s = new SocketAddress(AddressFamily, 30);
        byte[] d = BitConverter.GetBytes(direccion), g = Clave.ToByteArray();
        for (int i = 0; i < 8; i++) s[2 + i] = d[i];
        for (int i = 0; i < 16; i++) s[10 + i] = g[i];
        return s;
    }
}

static class Bt
{
    [StructLayout(LayoutKind.Sequential)] struct Busca { public int tam; public int autenticados, recordados, desconocidos, conectados, consultar; public byte tiempo; public IntPtr radio; }
    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)] struct Info
    {
        public int tam; public ulong direccion; public uint clase; public int conectado, recordado, autenticado;
        public long visto1, visto2, usado1, usado2; // dos SYSTEMTIME
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 248)] public string nombre;
    }
    [DllImport("bthprops.cpl", CharSet = CharSet.Unicode)] static extern IntPtr BluetoothFindFirstDevice(ref Busca b, ref Info i);
    [DllImport("bthprops.cpl", CharSet = CharSet.Unicode)] static extern bool BluetoothFindNextDevice(IntPtr h, ref Info i);
    [DllImport("bthprops.cpl")] static extern bool BluetoothFindDeviceClose(IntPtr h);

    public static List<Telefono> Vinculados()
    {
        List<Telefono> l = new List<Telefono>();
        Busca b = new Busca { autenticados = 1, recordados = 1 };
        b.tam = Marshal.SizeOf(b);
        Info i = new Info();
        i.tam = Marshal.SizeOf(typeof(Info));
        IntPtr h = BluetoothFindFirstDevice(ref b, ref i);
        if (h == IntPtr.Zero) return l;
        do { if ((i.clase >> 8 & 31) == 2) l.Add(new Telefono { Nombre = i.nombre, Direccion = i.direccion }); } while (BluetoothFindNextDevice(h, ref i));
        BluetoothFindDeviceClose(h);
        return l;
    }
}

// ---------- estado de la PC ----------

class Medidor
{
    [DllImport("kernel32.dll")] static extern bool GetSystemTimes(out long libre, out long nucleo, out long usuario);
    [DllImport("kernel32.dll")] static extern ulong GetTickCount64();
    [StructLayout(LayoutKind.Sequential)] struct Mem { public uint tam, carga; public ulong total, libre, a, b, c, d, e; }
    [DllImport("kernel32.dll")] static extern bool GlobalMemoryStatusEx(ref Mem m);

    long libre, total, baja, sube;
    DateTime cuando = DateTime.UtcNow;
    volatile string placa; // «uso, temperatura, memoria usada, memoria total»
    Process smi;
    readonly string cpu = Convert.ToString(Registry.GetValue(@"HKEY_LOCAL_MACHINE\HARDWARE\DESCRIPTION\System\CentralProcessor\0", "ProcessorNameString", "")).Trim();

    public void Empezar()
    {
        try
        {
            smi = Process.Start(new ProcessStartInfo("nvidia-smi", "--query-gpu=utilization.gpu,temperature.gpu,memory.used,memory.total --format=csv,noheader,nounits -l 2") { UseShellExecute = false, CreateNoWindow = true, RedirectStandardOutput = true });
            smi.OutputDataReceived += delegate(object o, DataReceivedEventArgs e) { if (e.Data != null) placa = e.Data; };
            smi.BeginOutputReadLine();
        }
        catch (Exception) { smi = null; } // sin placa NVIDIA no se muestra
    }

    public void Parar() { try { if (smi != null && !smi.HasExited) smi.Kill(); } catch (Exception) { } smi = null; placa = null; }

    static string N(double d) { return Math.Round(d, 2).ToString(CultureInfo.InvariantCulture); }
    static string T(string s) { return "\"" + s.Replace("\\", "\\\\").Replace("\"", "'") + "\""; }

    public string Leer()
    {
        long l, k, u;
        GetSystemTimes(out l, out k, out u);
        double uso = k + u - total > 0 ? 100.0 * (1 - (double)(l - libre) / (k + u - total)) : 0;
        libre = l; total = k + u;
        Mem m = new Mem();
        m.tam = (uint)Marshal.SizeOf(m);
        GlobalMemoryStatusEx(ref m);
        long b = 0, s = 0;
        foreach (NetworkInterface r in NetworkInterface.GetAllNetworkInterfaces())
            if (r.OperationalStatus == OperationalStatus.Up && (r.NetworkInterfaceType == NetworkInterfaceType.Ethernet || r.NetworkInterfaceType == NetworkInterfaceType.Wireless80211) && r.GetIPProperties().GatewayAddresses.Count > 0)
            { IPv4InterfaceStatistics q = r.GetIPv4Statistics(); b += q.BytesReceived; s += q.BytesSent; }
        double seg = Math.Max(0.2, (DateTime.UtcNow - cuando).TotalSeconds), kb = baja == 0 ? 0 : (b - baja) / seg / 1000, ks = sube == 0 ? 0 : (s - sube) / seg / 1000;
        cuando = DateTime.UtcNow; baja = b; sube = s;
        const double G = 1073741824.0;
        StringBuilder j = new StringBuilder("{\"t\":\"pc\",\"nombre\":" + T(Environment.MachineName) + ",\"cpu\":" + N(Math.Max(0, uso)).Split('.')[0] + ",\"cpuN\":" + T(cpu) + ",\"ram\":" + N((m.total - m.libre) / G) + ",\"ramT\":" + N(m.total / G)
            + ",\"baja\":" + N(Math.Max(0, kb)) + ",\"sube\":" + N(Math.Max(0, ks)) + ",\"prendida\":" + GetTickCount64() / 60000 + ",\"juego\":" + (Opciones.Si("robot") && Actividad.Juego() ? 1 : 0) + ",\"llamada\":" + (Opciones.Si("robot") && Actividad.Llamada() ? 1 : 0));
        string[] g = (placa ?? "").Split(',');
        int x;
        if (g.Length == 4 && int.TryParse(g[0].Trim(), out x)) j.Append(",\"gpu\":" + x + ",\"gpuC\":" + g[1].Trim() + ",\"vram\":" + N(double.Parse(g[2], CultureInfo.InvariantCulture) / 1024) + ",\"vramT\":" + N(double.Parse(g[3], CultureInfo.InvariantCulture) / 1024));
        j.Append(",\"discos\":[");
        bool primero = true;
        foreach (DriveInfo d in DriveInfo.GetDrives())
            try
            {
                if (d.DriveType != DriveType.Fixed || !d.IsReady) continue;
                j.Append((primero ? "" : ",") + "{\"n\":" + T(d.Name.Substring(0, 1)) + ",\"u\":" + N((d.TotalSize - d.AvailableFreeSpace) / G) + ",\"t\":" + N(d.TotalSize / G) + "}");
                primero = false;
            }
            catch (IOException) { }
        return j.Append("]}").ToString();
    }
}

// ---------- ventana ----------

class Programa : Application
{
    const string Vista = @"
<Window xmlns='http://schemas.microsoft.com/winfx/2006/xaml/presentation' xmlns:x='http://schemas.microsoft.com/winfx/2006/xaml'
  Title='Calex Desk' Width='780' Height='590' MinWidth='640' MinHeight='560' WindowStartupLocation='CenterScreen' Background='#0D0C0B' Foreground='White' FontFamily='Segoe UI Variable Text, Segoe UI' FontSize='15' AllowDrop='True' UseLayoutRounding='True'>
  <Window.Resources>
    <Style TargetType='Button'>
      <Setter Property='Foreground' Value='White'/><Setter Property='Background' Value='#2A2826'/><Setter Property='Padding' Value='16,10'/><Setter Property='Cursor' Value='Hand'/>
      <Setter Property='Template'><Setter.Value><ControlTemplate TargetType='Button'>
        <Border x:Name='b' CornerRadius='10' Background='{TemplateBinding Background}' Padding='{TemplateBinding Padding}' BorderThickness='2' BorderBrush='Transparent'><ContentPresenter HorizontalAlignment='{TemplateBinding HorizontalContentAlignment}' VerticalAlignment='Center'/></Border>
        <ControlTemplate.Triggers>
          <Trigger Property='IsMouseOver' Value='True'><Setter TargetName='b' Property='Opacity' Value='0.86'/></Trigger>
          <Trigger Property='IsPressed' Value='True'><Setter TargetName='b' Property='Opacity' Value='0.68'/></Trigger>
          <Trigger Property='IsKeyboardFocused' Value='True'><Setter TargetName='b' Property='BorderBrush' Value='White'/></Trigger>
        </ControlTemplate.Triggers></ControlTemplate></Setter.Value></Setter>
    </Style>
    <Style TargetType='ScrollBar'>
      <Setter Property='Width' Value='8'/><Setter Property='MinWidth' Value='8'/>
      <Setter Property='Template'><Setter.Value><ControlTemplate TargetType='ScrollBar'>
        <Track x:Name='PART_Track' IsDirectionReversed='True'>
          <Track.Thumb><Thumb><Thumb.Template><ControlTemplate TargetType='Thumb'><Border Width='4' CornerRadius='2' Background='#5A554E' HorizontalAlignment='Right'/></ControlTemplate></Thumb.Template></Thumb></Track.Thumb>
        </Track></ControlTemplate></Setter.Value></Setter>
    </Style>
    <Style x:Key='llave' TargetType='CheckBox'>
      <Setter Property='Cursor' Value='Hand'/><Setter Property='VerticalAlignment' Value='Center'/>
      <Setter Property='Template'><Setter.Value><ControlTemplate TargetType='CheckBox'>
        <Border x:Name='b' Width='46' Height='26' CornerRadius='13' Background='#4A4641' BorderThickness='2' BorderBrush='Transparent'><Ellipse x:Name='o' Width='16' Height='16' Fill='White' HorizontalAlignment='Left' Margin='3,0'/></Border>
        <ControlTemplate.Triggers>
          <Trigger Property='IsChecked' Value='True'><Setter TargetName='b' Property='Background' Value='#F2E6CE'/><Setter TargetName='o' Property='Fill' Value='#141210'/><Setter TargetName='o' Property='HorizontalAlignment' Value='Right'/></Trigger>
          <Trigger Property='IsKeyboardFocused' Value='True'><Setter TargetName='b' Property='BorderBrush' Value='White'/></Trigger>
        </ControlTemplate.Triggers></ControlTemplate></Setter.Value></Setter>
    </Style>
  </Window.Resources>
  <Grid Margin='26,22'>
    <Grid.ColumnDefinitions><ColumnDefinition Width='236'/><ColumnDefinition Width='26'/><ColumnDefinition/></Grid.ColumnDefinitions>
    <DockPanel>
      <TextBlock DockPanel.Dock='Top' Text='Tus celulares' FontSize='22' FontWeight='SemiBold' Margin='0,0,0,12'/>
      <StackPanel DockPanel.Dock='Bottom'>
        <Button x:Name='configurar' Content='Configuración' Margin='0,14,0,0' HorizontalAlignment='Left'/>
      </StackPanel>
      <StackPanel>
        <StackPanel x:Name='telefonos'/>
        <TextBlock x:Name='estado' Foreground='#B8B2A8' TextWrapping='Wrap' Margin='0,6,0,0'/>
        <Button x:Name='vincular' Content='Vincular un celular' Margin='0,14,0,0' HorizontalAlignment='Left'/>
      </StackPanel>
    </DockPanel>
    <Grid Grid.Column='2'>
      <Grid.RowDefinitions><RowDefinition Height='190'/><RowDefinition/></Grid.RowDefinitions>
      <Border x:Name='zona' CornerRadius='18' Background='#1B1917'>
        <StackPanel VerticalAlignment='Center' HorizontalAlignment='Center'>
          <TextBlock x:Name='zonaTexto' Text='Soltá archivos acá' FontSize='24' FontWeight='SemiBold' HorizontalAlignment='Center'/>
          <TextBlock Text='Llegan al celular por Bluetooth' Foreground='#B8B2A8' HorizontalAlignment='Center' Margin='0,4,0,16'/>
          <Button x:Name='elegir' Content='Elegir archivos' Background='#F2E6CE' Foreground='#141210' FontWeight='SemiBold' HorizontalAlignment='Center'/>
        </StackPanel>
      </Border>
      <DockPanel Grid.Row='1' Margin='0,18,0,0'>
        <StackPanel x:Name='bateriaCaja' Orientation='Horizontal' VerticalAlignment='Center' Visibility='Collapsed' DockPanel.Dock='Top' Margin='0,0,0,12' ToolTip='Batería del celular conectado'>
          <TextBlock Text='&#xE8EA;' FontFamily='Segoe Fluent Icons, Segoe MDL2 Assets' FontSize='16' VerticalAlignment='Center' Margin='0,0,6,0'/>
          <TextBlock x:Name='bateriaCelu' FontWeight='SemiBold' VerticalAlignment='Center' TextTrimming='CharacterEllipsis' Margin='0,0,10,0'/>
          <Border Width='30' Height='15' x:Name='bateriaPila' CornerRadius='4' BorderBrush='#8C8780' BorderThickness='1.5' Padding='2' VerticalAlignment='Center'>
            <Border x:Name='bateriaNivel' CornerRadius='2' HorizontalAlignment='Left' Width='10' Background='#34C759'/>
          </Border>
          <Border Width='2.5' Height='6' CornerRadius='0,1.5,1.5,0' Background='#8C8780' VerticalAlignment='Center' Margin='1,0,0,0'/>
          <TextBlock x:Name='bateria' Margin='8,0,0,0' VerticalAlignment='Center' FontWeight='SemiBold'/>
        </StackPanel>
        <DockPanel DockPanel.Dock='Top' Margin='0,0,0,18' LastChildFill='False'>
          <Button x:Name='sonar' DockPanel.Dock='Right' Content='Hacer sonar el celular' Padding='12,6' FontSize='13' Margin='8,0,0,0'/>
          <Button x:Name='foco' DockPanel.Dock='Right' Content='Concentrarme 25 min' Padding='12,6' FontSize='13'/>
        </DockPanel>
        <DockPanel DockPanel.Dock='Top' Margin='0,0,0,8'>
          <Button x:Name='carpeta' DockPanel.Dock='Right' Content='Abrir recibidos' Padding='12,6' FontSize='13'/>
          <TextBlock Text='Archivos' FontSize='17' FontWeight='SemiBold' VerticalAlignment='Center'/>
        </DockPanel>
        <ScrollViewer VerticalScrollBarVisibility='Auto'><StackPanel x:Name='lista'/></ScrollViewer>
      </DockPanel>
    </Grid>
    <Grid x:Name='configuracion' Grid.ColumnSpan='3' Background='#0D0C0B' Visibility='Collapsed'>
      <DockPanel>
        <DockPanel DockPanel.Dock='Top' Margin='0,0,0,20'>
          <Button x:Name='volver' DockPanel.Dock='Right' Content='Volver' IsCancel='True'/>
          <TextBlock Text='Configuración' FontSize='22' FontWeight='SemiBold' VerticalAlignment='Center'/>
        </DockPanel>
        <ScrollViewer VerticalScrollBarVisibility='Auto' Margin='0,0,-14,0'><StackPanel Margin='0,0,6,0'>
        <Border CornerRadius='18' Background='#1B1917' Padding='22,18'>
          <DockPanel>
            <Button x:Name='actualizar' DockPanel.Dock='Right' Content='Buscar actualizaciones' Background='#F2E6CE' Foreground='#141210' FontWeight='SemiBold' VerticalAlignment='Center' Margin='18,0,0,0'/>
            <StackPanel VerticalAlignment='Center'>
              <TextBlock Text='Actualizaciones' FontSize='17' FontWeight='SemiBold'/>
              <TextBlock x:Name='version' Foreground='#B8B2A8' TextWrapping='Wrap' Margin='0,4,0,0'/>
            </StackPanel>
          </DockPanel>
        </Border>
        <Border CornerRadius='18' Background='#1B1917' Padding='22,8' Margin='0,14,0,0'><StackPanel x:Name='opciones'/></Border>
        <Border CornerRadius='18' Background='#1B1917' Padding='22,18' Margin='0,14,0,0'>
          <DockPanel>
            <Button x:Name='prender' DockPanel.Dock='Right' Content='Preparar' VerticalAlignment='Center' Margin='18,0,0,0'/>
            <StackPanel VerticalAlignment='Center'>
              <TextBlock Text='Prender la PC desde el celular' FontSize='17' FontWeight='SemiBold'/>
              <TextBlock Foreground='#B8B2A8' TextWrapping='Wrap' Margin='0,4,0,0' Text='Activa Wake on LAN en Windows. También hay que activarlo en la BIOS y usar cable de red.'/>
            </StackPanel>
          </DockPanel>
        </Border>
        <Border CornerRadius='18' Background='#1B1917' Padding='22,18' Margin='0,14,0,0'>
          <DockPanel>
            <Button x:Name='otraCarpeta' DockPanel.Dock='Right' Content='Cambiar carpeta' VerticalAlignment='Center' Margin='18,0,0,0'/>
            <StackPanel VerticalAlignment='Center'>
              <TextBlock Text='Archivos recibidos' FontSize='17' FontWeight='SemiBold'/>
              <TextBlock x:Name='donde' Foreground='#B8B2A8' TextTrimming='CharacterEllipsis' Margin='0,4,0,0'/>
            </StackPanel>
          </DockPanel>
        </Border>
        </StackPanel></ScrollViewer>
      </DockPanel>
    </Grid>
  </Grid>
</Window>";

    [DllImport("dwmapi.dll")] static extern int DwmSetWindowAttribute(IntPtr h, int a, ref int v, int t);

    static readonly string Guardado = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "CalexDesk", "celular.txt");
    static string Recibidos { get { return Opciones.Dato("carpeta", Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Downloads", "Calex")); } }

    Window v;
    volatile Enlace enlace;
    volatile Telefono elegido;
    readonly Medidor medidor = new Medidor();
    readonly Suena suena = new Suena();
    readonly AutoResetEvent timbre = new AutoResetEvent(false);
    readonly Dictionary<string, TextBlock> filas = new Dictionary<string, TextBlock>();

    T E<T>(string n) where T : class { return v.FindName(n) as T; }
    void Aca(Action a) { Dispatcher.BeginInvoke(a); }

    static Mutex unica; // una sola copia abierta a la vez
    Version hay;        // versión nueva encontrada

    static EventWaitHandle llamado;
    bool oculta;
    System.Windows.Forms.NotifyIcon icono;

    void Mostrar()
    {
        v.Show();
        if (v.WindowState == WindowState.Minimized) v.WindowState = WindowState.Normal;
        v.Activate();
    }

    void Salir()
    {
        medidor.Parar();
        if (icono != null) icono.Dispose();
        Luces.Devolver();
        Environment.Exit(0);
    }

    /// <summary>El icono al lado del reloj existe solo si la app puede quedar ahí.</summary>
    void Icono()
    {
        bool si = Opciones.Si("fondo");
        if (si == (icono != null)) return;
        if (!si) { icono.Dispose(); icono = null; return; }
        icono = new System.Windows.Forms.NotifyIcon { Text = "Calex Desk", Icon = System.Drawing.Icon.ExtractAssociatedIcon(Assembly.GetExecutingAssembly().Location), Visible = true };
        icono.MouseClick += delegate(object o, System.Windows.Forms.MouseEventArgs e) { if (e.Button == System.Windows.Forms.MouseButtons.Left) Aca(Mostrar); };
        icono.ContextMenuStrip = new System.Windows.Forms.ContextMenuStrip();
        icono.ContextMenuStrip.Items.Add("Abrir Calex Desk", null, delegate { Aca(Mostrar); });
        icono.ContextMenuStrip.Items.Add("Salir", null, delegate { Aca(Salir); });
    }

    void Opcion(string clave, string titulo, string detalle, Action cambio)
    {
        CheckBox k = new CheckBox { Style = (Style)v.FindResource("llave"), IsChecked = Opciones.Si(clave), Margin = new Thickness(18, 0, 0, 0) };
        System.Windows.Automation.AutomationProperties.SetName(k, titulo);
        StackPanel t = new StackPanel();
        t.Children.Add(new TextBlock { Text = titulo, FontSize = 16 });
        t.Children.Add(new TextBlock { Text = detalle, FontSize = 13, TextWrapping = TextWrapping.Wrap, Foreground = new SolidColorBrush(Color.FromRgb(0xB8, 0xB2, 0xA8)) });
        DockPanel d = new DockPanel { Margin = new Thickness(0, 10, 0, 10), Background = Brushes.Transparent, Cursor = System.Windows.Input.Cursors.Hand };
        DockPanel.SetDock(k, Dock.Right);
        d.Children.Add(k);
        d.Children.Add(t);
        t.MouseLeftButtonUp += delegate { k.IsChecked = k.IsChecked != true; };
        RoutedEventHandler h = delegate { Opciones.Poner(clave, k.IsChecked == true); cambio(); };
        k.Checked += h;
        k.Unchecked += h;
        E<StackPanel>("opciones").Children.Add(d);
    }

    void Configurar()
    {
        Opcion("arranque", "Abrir con Windows", "Arranca sola, sin mostrar la ventana.", delegate { });
        Opcion("fondo", "Seguir abierta al cerrar la ventana", "Queda al lado del reloj, conectada con el celular.", Icono);
        Opcion("voz", "Órdenes por voz", "El celular puede bloquear la PC, cambiar el volumen y sacar capturas.", delegate { });
        Opcion("robot", "El robot reacciona a la PC", "Usa auriculares en los juegos y se queda callado en las llamadas.", delegate { });
        Opcion("avisos", "Notificaciones del celular", "Aparecen abajo a la derecha y se pueden responder desde acá.", delegate { });
        Opcion("musicaCel", "Música del celular", "Lo que suena en el celular aparece abajo a la izquierda, con sus botones.", delegate { if (!Opciones.Si("musicaCel")) Reproductor.Esconder(); });
        Opcion("portapapeles", "Compartir lo copiado", "Lo que copiás acá se puede pegar en los celulares, y al revés.", delegate { });
        bool teclado = false;
        try { using (Teclado t = Teclado.Buscar()) teclado = t != null; } catch (Exception) { }
        Opcion("luces", "Teclado RGB del color de la música", teclado ? "Toma el mismo color que Calex Desk. Al apagarlo vuelve la luz que tenías." : "No encontré un teclado RGB compatible conectado.", Luces.Revisar);
        Luces.Revisar();
        Opcion("novedades", "Avisar si hay una versión nueva", "Se fija al abrir la app. Nunca la instala sin preguntarte.", delegate { });
        if (Opciones.Si("arranque")) Opciones.Poner("arranque", true); // por si la app cambió de carpeta
        Icono();
        E<TextBlock>("donde").Text = Recibidos;
        E<Button>("prender").Click += delegate { Extras.PrepararParaPrender(); };
        E<Button>("otraCarpeta").Click += delegate
        {
            using (System.Windows.Forms.FolderBrowserDialog d = new System.Windows.Forms.FolderBrowserDialog { Description = "Dónde guardar lo que llega del celular", SelectedPath = Recibidos })
            {
                if (d.ShowDialog() != System.Windows.Forms.DialogResult.OK) return;
                Opciones.Guardar("carpeta", d.SelectedPath);
                E<TextBlock>("donde").Text = d.SelectedPath;
                Enlace e = enlace;
                if (e != null) e.Carpeta = d.SelectedPath;
            }
        };
        new Thread(delegate() { while (true) { llamado.WaitOne(); Aca(Mostrar); } }) { IsBackground = true }.Start();
        new Thread(delegate()
        {
            Thread.Sleep(1500);
            Novedad.Limpiar();
            // las versiones viejas no se pueden usar: se busca siempre, aunque esté apagado el aviso
            try
            {
                Version u = Novedad.Ultima();
                if (u > Novedad.Actual) Aca(delegate { Obligar(u); });
            }
            catch (Exception) { } // sin internet no se bloquea: se puede buscar a mano
        }) { IsBackground = true }.Start();
    }

    /// <summary>Hay una versión más nueva: esta ya no se puede usar. Queda solo el botón para instalarla.</summary>
    void Obligar(Version u)
    {
        obligada = true;
        Enlace e = enlace;
        if (e != null) e.Cerrar(); // sin conexión con el celular hasta actualizar
        if (E<Button>("actualizar").IsEnabled) hay = u;
        E<Grid>("configuracion").Visibility = Visibility.Visible;
        E<Button>("volver").Visibility = Visibility.Collapsed;
        E<Button>("configurar").Content = "Hay que actualizar";
        E<Button>("actualizar").Content = "Instalar la " + u;
        E<TextBlock>("version").Text = "Esta versión ya no se puede usar. Instalá la " + u + " para seguir (tenés la " + Novedad.Actual + ").";
        E<TextBlock>("version").Foreground = new SolidColorBrush(Color.FromRgb(0xFF, 0xB4, 0xA8));
        Mostrar();
        E<Button>("actualizar").Focus();
    }

    volatile bool obligada;

    /// <summary>El mismo botón busca y, si hay algo nuevo, instala.</summary>
    void Actualizar()
    {
        Button b = E<Button>("actualizar");
        TextBlock t = E<TextBlock>("version");
        Version esta = hay;
        b.IsEnabled = false;
        t.Text = esta == null ? "Buscando…" : "Descargando la " + esta + "…";
        new Thread(delegate()
        {
            string dice, boton = "Buscar actualizaciones";
            bool lista = false;
            try
            {
                if (esta != null)
                {
                    Novedad.Instalar(esta, delegate(int p) { Aca(delegate { if (!b.IsEnabled) t.Text = "Descargando la " + esta + " · " + p + " %"; }); });
                    dice = "Abriendo la " + esta + "…";
                    lista = true;
                }
                else
                {
                    Version u = Novedad.Ultima();
                    if (u > Novedad.Actual) { hay = u; dice = "Está disponible la " + u + ". Tenés la " + Novedad.Actual + "."; boton = "Instalar la " + u; }
                    else dice = "Tenés la " + Novedad.Actual + ", la más nueva.";
                }
            }
            catch (UnauthorizedAccessException) { dice = "Windows no deja cambiar archivos en esta carpeta. Mové Calex Desk a otra, por ejemplo Documentos, y probá de nuevo."; hay = null; }
            catch (WebException) { dice = "No se pudo conectar con GitHub. Revisá internet y probá de nuevo."; hay = null; }
            catch (Exception x) { dice = "No se pudo actualizar: " + x.Message; hay = null; }
            Aca(delegate
            {
                t.Text = dice;
                b.Content = boton;
                b.IsEnabled = !lista;
                if (!lista) return;
                unica.Close(); // le deja el lugar a la nueva
                Process.Start(Assembly.GetExecutingAssembly().Location);
                Salir();
            });
        }) { IsBackground = true }.Start();
    }

    [STAThread] static void Main(string[] a)
    {
        bool nuevo;
        llamado = new EventWaitHandle(false, EventResetMode.AutoReset, "CalexDesk-PC-abrir");
        using (unica = new Mutex(true, "CalexDesk-PC", out nuevo)) { if (nuevo) new Programa { oculta = a.Length > 0 && a[0] == "-oculta" }.Run(); else llamado.Set(); } // ya estaba abierta: la muestra
    }

    protected override void OnStartup(StartupEventArgs a)
    {
        v = (Window)XamlReader.Parse(Vista);
        v.SourceInitialized += delegate
        {
            IntPtr h = new WindowInteropHelper(v).Handle;
            int si = 1;
            DwmSetWindowAttribute(h, 20, ref si, 4); // barra de título oscura
            Portapapeles.Escuchar(v);
        };
        Extras.Hilo = Dispatcher;
        Extras.Enlace = delegate { return enlace; };
        Extras.Rapido = Rapido;
        new WindowInteropHelper(v).EnsureHandle(); // aunque arranque oculta, escucha lo que copiás
        E<Button>("elegir").Click += delegate
        {
            OpenFileDialog d = new OpenFileDialog { Multiselect = true, Title = "Elegir archivos para el celular" };
            if (d.ShowDialog(v) == true) Enviar(d.FileNames);
        };
        E<Button>("vincular").Click += delegate { Process.Start("ms-settings:bluetooth"); };
        Foco.Decir = delegate(string m) { Enlace e = enlace; if (e != null) try { e.Decir(m); } catch (Exception) { } };
        Foco.Avisar = delegate(string m) { if (icono != null) icono.ShowBalloonTip(5000, "Calex Desk", m, System.Windows.Forms.ToolTipIcon.None); };
        Foco.Cambio = delegate { E<Button>("foco").Content = Foco.Activo ? "Terminar concentración" : "Concentrarme 25 min"; };
        Bateria.Mostrar = delegate(int n, bool carga)
        {
            E<StackPanel>("bateriaCaja").Visibility = n < 0 ? Visibility.Collapsed : Visibility.Visible;
            if (icono != null) icono.Text = n < 0 ? "Calex Desk" : "Calex Desk · celular " + n + " %" + (carga ? " cargando" : "");
            if (n < 0) return;
            // verde cargando o con más de la mitad, amarillo hasta el 20 %, rojo abajo de eso
            Color tono = carga || n > 50 ? Color.FromRgb(0x34, 0xC7, 0x59) : n > 20 ? Color.FromRgb(0xFF, 0xCC, 0x00) : Color.FromRgb(0xFF, 0x3B, 0x30);
            E<Border>("bateriaNivel").Background = new SolidColorBrush(tono);
            E<Border>("bateriaPila").BorderBrush = new SolidColorBrush(Color.FromArgb(0xC0, tono.R, tono.G, tono.B));
            E<Border>("bateriaNivel").Width = Math.Max(2, 23 * n / 100.0);
            Telefono quien = elegido;
            E<TextBlock>("bateriaCelu").Text = quien == null ? "Celular" : quien.Nombre;
            E<TextBlock>("bateria").Text = (carga ? "⚡ " : "") + n + " %";
            E<TextBlock>("bateria").Foreground = new SolidColorBrush(tono);
        };
        Bateria.Avisar = Foco.Avisar;
        E<Button>("foco").Click += delegate { if (Foco.Activo) Foco.Parar(false); else Foco.Empezar(25); };
        E<Button>("sonar").Click += delegate
        {
            if (enlace == null) { Anotar("aviso", "Conectá el celular para hacerlo sonar.", true); return; }
            Extras.Sonar();
            Anotar("aviso", "El celular está sonando.", false);
        };
        E<Button>("carpeta").Click += delegate { Directory.CreateDirectory(Recibidos); Process.Start("explorer.exe", "\"" + Recibidos + "\""); };
        E<TextBlock>("version").Text = "Tenés la versión " + Novedad.Actual;
        E<Button>("configurar").Click += delegate { E<Grid>("configuracion").Visibility = Visibility.Visible; E<Button>("actualizar").Focus(); };
        E<Button>("volver").Click += delegate { E<Grid>("configuracion").Visibility = Visibility.Collapsed; E<Button>("configurar").Focus(); };
        E<Button>("actualizar").Click += delegate { Actualizar(); };
        Configurar();
        v.DragEnter += delegate(object o, DragEventArgs e) { E<TextBlock>("zonaTexto").Text = "Soltá para enviar"; };
        v.DragLeave += delegate { E<TextBlock>("zonaTexto").Text = "Soltá archivos acá"; };
        v.DragOver += delegate(object o, DragEventArgs e) { e.Effects = e.Data.GetDataPresent(DataFormats.FileDrop) ? DragDropEffects.Copy : DragDropEffects.None; e.Handled = true; };
        v.Drop += delegate(object o, DragEventArgs e) { E<TextBlock>("zonaTexto").Text = "Soltá archivos acá"; Enviar(e.Data.GetData(DataFormats.FileDrop) as string[]); };
        v.Activated += delegate { Buscar(); };
        v.Closing += delegate(object o, System.ComponentModel.CancelEventArgs e) { if (icono != null) { e.Cancel = true; v.Hide(); } };
        v.Closed += delegate { Salir(); };
        Buscar();
        if (oculta && icono == null) v.WindowState = WindowState.Minimized;
        if (!oculta || icono == null) v.Show();
        new Thread(Conectar) { IsBackground = true }.Start();
        new Thread(Contar) { IsBackground = true }.Start();
        new Thread(delegate() { suena.Seguir(delegate { return enlace; }); }) { IsBackground = true }.Start();
    }

    void Buscar()
    {
        List<Telefono> l;
        try { l = Bt.Vinculados(); } catch (Exception) { l = new List<Telefono>(); }
        StackPanel s = E<StackPanel>("telefonos");
        s.Children.Clear();
        if (elegido == null)
        {
            string g = File.Exists(Guardado) ? File.ReadAllText(Guardado).Trim() : "";
            foreach (Telefono t in l) if (t.Direccion.ToString() == g) elegido = t;
            if (elegido == null && l.Count == 1) elegido = l[0];
            timbre.Set();
        }
        foreach (Telefono t in l)
        {
            Telefono este = t;
            Button b = new Button { Content = t.Nombre, Margin = new Thickness(0, 0, 0, 8), HorizontalContentAlignment = HorizontalAlignment.Left, Tag = t };
            b.Click += delegate
            {
                elegido = este;
                Directory.CreateDirectory(Path.GetDirectoryName(Guardado));
                File.WriteAllText(Guardado, este.Direccion.ToString());
                Enlace e = enlace;
                if (e != null) e.Cerrar();
                timbre.Set();
                Pintar();
            };
            s.Children.Add(b);
        }
        Pintar();
    }

    void Pintar()
    {
        Telefono t = elegido;
        foreach (Button b in E<StackPanel>("telefonos").Children)
        {
            bool este = t != null && ((Telefono)b.Tag).Direccion == t.Direccion;
            b.Background = este ? new SolidColorBrush(Color.FromRgb(0x4A, 0x43, 0x38)) : new SolidColorBrush(Color.FromRgb(0x1B, 0x19, 0x17));
        }
        Enlace e = enlace;
        E<TextBlock>("estado").Text = t == null ? "Vinculá el celular por Bluetooth y elegilo acá."
            : e == null ? "Buscando " + t.Nombre + "… En el celular abrí Calex Desk, entrá a Ajustes → PC y elegí esta PC."
            : "Conectado";
    }

    volatile Enlace rapido;

    /// <summary>El celular abrió una puerta por Wi-Fi: los archivos van por ahí, mucho más rápido que por Bluetooth.</summary>
    void Rapido(string ip, int puerto, string clave)
    {
        Enlace principal = enlace;
        if (principal == null || puerto <= 0 || !System.Text.RegularExpressions.Regex.IsMatch(ip, @"^(10|172|192)\.[0-9.]+$") || !System.Text.RegularExpressions.Regex.IsMatch(clave, "^[0-9a-f]{32}$")) return;
        new Thread(delegate()
        {
            TcpClient t = new TcpClient { NoDelay = true, ReceiveBufferSize = 1 << 20, SendBufferSize = 1 << 20 };
            try
            {
                IAsyncResult c = t.BeginConnect(ip, puerto, null, null);
                if (!c.AsyncWaitHandle.WaitOne(4000)) { t.Close(); return; } // otra red: sigue por Bluetooth
                t.EndConnect(c);
                NetworkStream s = t.GetStream();
                byte[] k = Encoding.ASCII.GetBytes(clave + "\n");
                s.Write(k, 0, k.Length);
                Enlace r = new Enlace(s) { Carpeta = Recibidos, Avance = principal.Avance, Fin = principal.Fin };
                r.Cerrado = delegate { if (rapido == r) rapido = null; };
                Enlace viejo = rapido;
                rapido = r;
                if (viejo != null) viejo.Cerrar();
                r.Empezar();
            }
            catch (Exception) { t.Close(); }
        }) { IsBackground = true }.Start();
    }

    void Enviar(string[] l)
    {
        if (l == null) return;
        Enlace e = rapido ?? enlace;
        if (e == null) { Anotar("aviso", "Primero conectá un celular.", true); return; }
        foreach (string r in l)
            if (File.Exists(r)) { Anotar("s" + Path.GetFileName(r), Path.GetFileName(r) + " · en espera", false); e.Archivo(r); }
            else Anotar("s" + Path.GetFileName(r), Path.GetFileName(r) + " es una carpeta. Comprimila y mandala como .zip.", true);
    }

    void Anotar(string clave, string texto, bool error)
    {
        TextBlock t;
        if (!filas.TryGetValue(clave, out t))
        {
            filas[clave] = t = new TextBlock { TextTrimming = TextTrimming.CharacterEllipsis, Margin = new Thickness(0, 5, 0, 5) };
            E<StackPanel>("lista").Children.Insert(0, t);
        }
        t.Text = texto;
        t.ToolTip = texto;
        t.Foreground = error ? new SolidColorBrush(Color.FromRgb(0xFF, 0x8A, 0x80)) : Brushes.White;
    }

    /// <summary>Busca al celular hasta encontrarlo y vuelve a empezar si se corta.</summary>
    void Conectar()
    {
        while (true)
        {
            Telefono t = elegido;
            if (obligada) { timbre.WaitOne(5000); continue; } // versión vieja: no se usa hasta actualizar
            if (t == null) { timbre.WaitOne(); continue; }
            Socket s = null;
            try
            {
                s = new Socket((AddressFamily)32, SocketType.Stream, (ProtocolType)3);
                s.Connect(new PuntoBt(t.Direccion));
                Enlace e = new Enlace(new NetworkStream(s, true)) { Carpeta = Recibidos };
                ManualResetEvent fin = new ManualResetEvent(false);
                e.Texto = delegate(string m)
                {
                    if (Extras.Atender(m)) return; // notificaciones, lo copiado y la cámara
                    else if (m.StartsWith("o ")) suena.Orden(m.Substring(2));
                    else if (m.StartsWith("l ")) Luces.Color(m.Substring(2));
                    else if (m.StartsWith("c "))
                    {
                        string hecho = Opciones.Si("voz") ? Pedidos.Hacer(m.Substring(2)) : "La PC tiene apagadas las órdenes por voz";
                        if (hecho != "") e.Decir("{\"t\":\"hecho\",\"s\":\"" + hecho + "\"}");
                    }
                    else if (m.StartsWith("u ") && System.Text.RegularExpressions.Regex.IsMatch(m.Substring(2), @"^(spotify:(playlist|album|artist):[A-Za-z0-9]{10,40}|https://music\.youtube\.com/playlist\?list=[A-Za-z0-9_-]{10,80})$"))
                        try { Process.Start(m.Substring(2)); } catch (Exception) { Aca(delegate { Anotar("aviso", "No hay ninguna app para abrir esa playlist.", true); }); }
                };
                e.Avance = delegate(string n, bool sale, int p) { if (n.StartsWith(Respaldo.Prefijo)) return; Aca(delegate { Anotar((sale ? "s" : "r") + n, n + (sale ? " · enviando " : " · recibiendo ") + p + " %", false); }); };
                e.Fin = delegate(string n, bool sale, string error) { if (n.StartsWith(Respaldo.Prefijo)) { if (error == null) Aca(delegate { Anotar("respaldo", "Respaldo del celular: llegó " + n.Substring(n.IndexOf('~') + 1), false); }); return; } Aca(delegate { Anotar((sale ? "s" : "r") + n, n + " · " + (error ?? (sale ? "enviado" : "recibido")), error != null); }); };
                e.Cerrado = delegate { Enlace r = rapido; rapido = null; if (r != null) r.Cerrar(); Luces.Color(""); Aca(delegate { Visor.Poner(""); Reproductor.Esconder(); Bateria.Fuera(); }); fin.Set(); };
                enlace = e;
                e.Empezar();
                try { e.Decir(Extras.Equipo()); } catch (Exception) { } // para que el celular sepa cómo prenderla
                Aca(Foco.Reenviar); // si estaba en concentración, el celular también muestra el tiempo
                Aca(Pintar);
                fin.WaitOne();
                enlace = null;
                Aca(Pintar);
            }
            catch (Exception x)
            {
                if (s != null) s.Close();
                if (!(x is SocketException)) Aca(delegate { Anotar("aviso", "Bluetooth: " + x.Message, true); });
            }
            timbre.WaitOne(5000);
        }
    }

    /// <summary>Le cuenta al celular cómo está la PC. Solo mide mientras hay conexión.</summary>
    void Contar()
    {
        bool midiendo = false;
        while (true)
        {
            Enlace e = enlace;
            if (e != null && !midiendo) medidor.Empezar();
            if (e == null && midiendo) medidor.Parar();
            midiendo = e != null;
            if (midiendo) try { e.Decir(medidor.Leer()); } catch (Exception x) { Debug.WriteLine(x); }
            Thread.Sleep(1500);
        }
    }
}
