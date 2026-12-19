using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Reflection;
using System.Runtime.CompilerServices;
using System.Runtime.InteropServices;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

namespace KotoStream.Windows
{
    internal static class Program
    {
        [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
        private static extern bool SetDllDirectory(string lpPathName);

        [DllImport("user32.dll")]
        private static extern bool SetProcessDPIAware();

        [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
        private static extern IntPtr ShellExecute(IntPtr hwnd, string lpOperation, string lpFile, string lpParameters, string lpDirectory, int nShowCmd);

        private static string _runtimeDir = string.Empty;

        [STAThread]
        private static int Main(string[] args)
        {
            try { SetProcessDPIAware(); } catch { }

            PrepareEmbeddedWebView2Runtime();

            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);

            bool startTv = HasArg(args, "--tv") || HasArg(args, "/tv");
            bool smokeTest = HasArg(args, "--smoke-test");
            bool install = HasArg(args, "--install") || HasArg(args, "/install");
            bool uninstall = HasArg(args, "--uninstall") || HasArg(args, "/uninstall");
            bool silent = HasArg(args, "--silent") || HasArg(args, "/silent") || HasArg(args, "-s");

            // Check if already installed
            string installDir = GetInstallDir();
            bool isInstalled = !string.IsNullOrEmpty(installDir) && Directory.Exists(installDir);
            string installedExe = isInstalled ? Path.Combine(installDir, "KotoStream.exe") : null;
            string currentExe = Assembly.GetExecutingAssembly().Location;

            // If running from install directory with no special args, just run the app
            if (isInstalled && currentExe.StartsWith(installDir, StringComparison.OrdinalIgnoreCase) && !install && !uninstall)
            {
                return RunApp(startTv, smokeTest);
            }

            // If not installed, or explicitly asked to install, do the installation
            if (!isInstalled || install)
            {
                if (InstallApp(silent))
                {
                    if (!silent)
                    {
                        MessageBox.Show("KotoStream installed successfully!\n\nYou can now launch it from Start Menu or Desktop.", "KotoStream Setup", MessageBoxButtons.OK, MessageBoxIcon.Information);
                    }
                    // Launch the installed version
                    LaunchInstalledApp(startTv);
                    return 0;
                }
                else
                {
                    if (!silent)
                    {
                        MessageBox.Show("Installation failed. Running in portable mode.", "KotoStream Setup", MessageBoxButtons.OK, MessageBoxIcon.Warning);
                    }
                    // Fall through to portable mode
                }
            }

            if (uninstall)
            {
                return UninstallApp(silent) ? 0 : 1;
            }

            // Already installed but running from elsewhere - launch installed version
            if (isInstalled && File.Exists(installedExe))
            {
                LaunchInstalledApp(startTv);
                return 0;
            }

            // Fallback: run portable
            return RunApp(startTv, smokeTest);
        }

        private static bool HasArg(string[] args, string flag)
        {
            if (args == null) return false;
            for (int i = 0; i < args.Length; i++)
            {
                if (string.Equals(args[i], flag, StringComparison.OrdinalIgnoreCase)) return true;
            }
            return false;
        }

        private static string GetInstallDir()
        {
            try
            {
                using (var key = Microsoft.Win32.Registry.CurrentUser.OpenSubKey(@"Software\KotoStream"))
                {
                    if (key != null)
                    {
                        return key.GetValue("InstallDir") as string;
                    }
                }
                using (var key = Microsoft.Win32.Registry.LocalMachine.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Uninstall\KotoStream"))
                {
                    if (key != null)
                    {
                        return key.GetValue("InstallLocation") as string;
                    }
                }
            }
            catch { }
            return null;
        }

        private static bool InstallApp(bool silent)
        {
            try
            {
                string sourceExe = Assembly.GetExecutingAssembly().Location;
                string programFiles = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles);
                string installDir = Path.Combine(programFiles, "KotoStream");
                string targetExe = Path.Combine(installDir, "KotoStream.exe");

                // Create install directory
                Directory.CreateDirectory(installDir);

                // Copy self to install directory
                File.Copy(sourceExe, targetExe, true);

                // Create uninstaller (copy of self)
                string uninstallExe = Path.Combine(installDir, "uninstall.exe");
                File.Copy(sourceExe, uninstallExe, true);

                // Register uninstaller in Windows
                using (var key = Microsoft.Win32.Registry.LocalMachine.CreateSubKey(@"Software\Microsoft\Windows\CurrentVersion\Uninstall\KotoStream"))
                {
                    key.SetValue("DisplayName", "KotoStream");
                    key.SetValue("UninstallString", "\"" + uninstallExe + "\" /uninstall /silent");
                    key.SetValue("DisplayVersion", "1.2.0");
                    key.SetValue("Publisher", "KotoStream");
                    key.SetValue("URLInfoAbout", "https://kotostream.dpdns.org");
                    key.SetValue("InstallLocation", installDir);
                    key.SetValue("NoModify", 1);
                    key.SetValue("NoRepair", 1);
                    key.SetValue("DisplayIcon", targetExe);
                }

                // Write our own registry for detection
                using (var key = Microsoft.Win32.Registry.CurrentUser.CreateSubKey(@"Software\KotoStream"))
                {
                    key.SetValue("InstallDir", installDir);
                    key.SetValue("Version", "1.2.0");
                }

                // Create Start Menu shortcuts (All Users)
                string startMenuDir = Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.CommonStartMenu),
                    "Programs", "KotoStream");
                Directory.CreateDirectory(startMenuDir);
                CreateShortcut(Path.Combine(startMenuDir, "KotoStream.lnk"), targetExe, "", targetExe, "KotoStream - Anime Streaming");
                CreateShortcut(Path.Combine(startMenuDir, "Uninstall KotoStream.lnk"), uninstallExe, "/uninstall /silent", installDir, "Uninstall KotoStream");

                // Create Desktop shortcut (Current User)
                string desktopDir = Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory);
                CreateShortcut(Path.Combine(desktopDir, "KotoStream.lnk"), targetExe, "", targetExe, "KotoStream - Anime Streaming");

                // Register URL protocol for kotostream:// links (optional)
                RegisterUrlProtocol(targetExe);

                return true;
            }
            catch (Exception ex)
            {
                if (!silent)
                {
                    MessageBox.Show("Installation failed: " + ex.Message, "KotoStream Setup", MessageBoxButtons.OK, MessageBoxIcon.Error);
                }
                return false;
            }
        }

        private static void RegisterUrlProtocol(string exePath)
        {
            try
            {
                using (var key = Microsoft.Win32.Registry.CurrentUser.CreateSubKey(@"Software\Classes\kotostream"))
                {
                    key.SetValue("", "URL:KotoStream Protocol");
                    key.SetValue("URL Protocol", "");
                    using (var cmdKey = key.CreateSubKey(@"shell\open\command"))
                    {
                        cmdKey.SetValue("", "\"" + exePath + "\" \"%1\"");
                    }
                }
            }
            catch { }
        }

        private static bool UninstallApp(bool silent)
        {
            try
            {
                string installDir = GetInstallDir();
                if (string.IsNullOrEmpty(installDir) || !Directory.Exists(installDir))
                {
                    if (!silent) MessageBox.Show("KotoStream is not installed.", "KotoStream Uninstall", MessageBoxButtons.OK, MessageBoxIcon.Information);
                    return false;
                }

                if (!silent)
                {
                    var result = MessageBox.Show("Are you sure you want to uninstall KotoStream?", "KotoStream Uninstall", MessageBoxButtons.YesNo, MessageBoxIcon.Question);
                    if (result != DialogResult.Yes) return false;
                }

                // Remove Start Menu shortcuts
                string startMenuDir = Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.CommonStartMenu),
                    "Programs", "KotoStream");
                if (Directory.Exists(startMenuDir))
                {
                    File.Delete(Path.Combine(startMenuDir, "KotoStream.lnk"));
                    File.Delete(Path.Combine(startMenuDir, "Uninstall KotoStream.lnk"));
                    try { Directory.Delete(startMenuDir); } catch { }
                }

                // Remove Desktop shortcut
                string desktopDir = Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory);
                File.Delete(Path.Combine(desktopDir, "KotoStream.lnk"));

                // Remove URL protocol
                try { Microsoft.Win32.Registry.CurrentUser.DeleteSubKeyTree(@"Software\Classes\kotostream", false); } catch { }

                // Remove registry
                Microsoft.Win32.Registry.LocalMachine.DeleteSubKeyTree(@"Software\Microsoft\Windows\CurrentVersion\Uninstall\KotoStream", false);
                Microsoft.Win32.Registry.CurrentUser.DeleteSubKeyTree(@"Software\KotoStream", false);

                // Schedule directory deletion (since we might be running from it)
                string uninstallExe = Path.Combine(installDir, "uninstall.exe");
                if (File.Exists(uninstallExe))
                {
                    Process.Start(new ProcessStartInfo
                    {
                        FileName = "cmd.exe",
                        Arguments = "/c timeout /t 2 & rmdir /s /q \"" + installDir + "\"",
                        CreateNoWindow = true,
                        UseShellExecute = false
                    });
                }

                if (!silent) MessageBox.Show("KotoStream has been uninstalled.", "KotoStream Uninstall", MessageBoxButtons.OK, MessageBoxIcon.Information);
                return true;
            }
            catch (Exception ex)
            {
                if (!silent) MessageBox.Show("Uninstallation failed: " + ex.Message, "KotoStream Uninstall", MessageBoxButtons.OK, MessageBoxIcon.Error);
                return false;
            }
        }

        private static void LaunchInstalledApp(bool startTv)
        {
            try
            {
                string installDir = GetInstallDir();
                if (!string.IsNullOrEmpty(installDir))
                {
                    string targetExe = Path.Combine(installDir, "KotoStream.exe");
                    if (File.Exists(targetExe))
                    {
                        Process.Start(new ProcessStartInfo
                        {
                            FileName = targetExe,
                            Arguments = startTv ? "--tv" : "",
                            UseShellExecute = true
                        });
                    }
                }
            }
            catch { }
        }

        private static void CreateShortcut(string shortcutPath, string targetPath, string arguments, string workingDirectory, string description)
        {
            try
            {
                Type shellType = Type.GetTypeFromProgID("WScript.Shell");
                object shell = Activator.CreateInstance(shellType);
                object shortcut = shellType.InvokeMember("CreateShortcut",
                    System.Reflection.BindingFlags.InvokeMethod, null, shell, new object[] { shortcutPath });
                shortcut.GetType().InvokeMember("TargetPath",
                    System.Reflection.BindingFlags.SetProperty, null, shortcut, new object[] { targetPath });
                shortcut.GetType().InvokeMember("Arguments",
                    System.Reflection.BindingFlags.SetProperty, null, shortcut, new object[] { arguments });
                shortcut.GetType().InvokeMember("WorkingDirectory",
                    System.Reflection.BindingFlags.SetProperty, null, shortcut, new object[] { workingDirectory });
                shortcut.GetType().InvokeMember("Description",
                    System.Reflection.BindingFlags.SetProperty, null, shortcut, new object[] { description });
                shortcut.GetType().InvokeMember("IconLocation",
                    System.Reflection.BindingFlags.SetProperty, null, shortcut, new object[] { targetPath + ",0" });
                shortcut.GetType().InvokeMember("Save",
                    System.Reflection.BindingFlags.InvokeMethod, null, shortcut, null);
            }
            catch { }
        }

        private static void PrepareEmbeddedWebView2Runtime()
        {
            _runtimeDir = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "KotoStream",
                "runtime",
                "1.0.2903.40"
            );
            Directory.CreateDirectory(_runtimeDir);

            ExtractEmbeddedResource("KotoStream.Windows.WebView2Loader.dll", Path.Combine(_runtimeDir, "WebView2Loader.dll"));
            ExtractEmbeddedResource("KotoStream.Windows.Microsoft.Web.WebView2.Core.dll", Path.Combine(_runtimeDir, "Microsoft.Web.WebView2.Core.dll"));
            ExtractEmbeddedResource("KotoStream.Windows.Microsoft.Web.WebView2.WinForms.dll", Path.Combine(_runtimeDir, "Microsoft.Web.WebView2.WinForms.dll"));

            SetDllDirectory(_runtimeDir);

            AppDomain.CurrentDomain.AssemblyResolve += delegate (object sender, ResolveEventArgs eventArgs)
            {
                string simpleName = new AssemblyName(eventArgs.Name).Name;
                string candidate = Path.Combine(_runtimeDir, simpleName + ".dll");
                if (File.Exists(candidate))
                {
                    return Assembly.LoadFrom(candidate);
                }
                return null;
            };
        }

        private static void ExtractEmbeddedResource(string resourceName, string targetPath)
        {
            Assembly asm = Assembly.GetExecutingAssembly();
            using (Stream src = asm.GetManifestResourceStream(resourceName))
            {
                if (src == null) return;
                if (File.Exists(targetPath) && new FileInfo(targetPath).Length == src.Length) return;
                using (FileStream dst = new FileStream(targetPath, FileMode.Create, FileAccess.Write, FileShare.Read))
                {
                    src.CopyTo(dst);
                }
            }
        }

        [MethodImpl(MethodImplOptions.NoInlining)]
        private static int RunApp(bool startTv, bool smokeTest)
        {
            KotoMainForm form = new KotoMainForm(startTv, smokeTest);
            Application.Run(form);
            return form.SmokeTestPassed || !smokeTest ? 0 : 1;
        }
    }

    internal sealed class KotoMainForm : Form
    {
        private const string BaseUrl = "https://kotostream.dpdns.org";
        private const string AppHost = "kotostream.dpdns.org";
        private const int DWMWA_USE_IMMUTABLE_DARK_MODE = 20;

        [DllImport("dwmapi.dll")]
        private static extern int DwmSetWindowAttribute(IntPtr hwnd, int attr, ref int attrValue, int attrSize);

        private readonly WebView2 _webView;
        private readonly string _initialUrl;
        private readonly bool _smokeTest;
        private bool _isFullscreen;
        private FormWindowState _prevWindowState = FormWindowState.Normal;
        private FormBorderStyle _prevBorderStyle = FormBorderStyle.Sizable;
        private Rectangle _prevBounds;

        public bool SmokeTestPassed { get; private set; }

        public KotoMainForm(bool startTvMode, bool smokeTest)
        {
            _smokeTest = smokeTest;
            _initialUrl = startTvMode ? (BaseUrl + "/?source=tv&tv=1") : (BaseUrl + "/?source=windows");

            Text = startTvMode ? "KotoStream TV" : "KotoStream";
            BackColor = Color.FromArgb(8, 10, 15);
            MinimumSize = new Size(900, 560);
            Size = new Size(1366, 820);
            StartPosition = FormStartPosition.CenterScreen;
            KeyPreview = true;
            if (_smokeTest)
            {
                ShowInTaskbar = false;
                WindowState = FormWindowState.Minimized;
            }

            LoadEmbeddedIcon();
            ApplyDarkTitleBar();

            _webView = new WebView2();
            _webView.Dock = DockStyle.Fill;
            _webView.DefaultBackgroundColor = Color.FromArgb(8, 10, 15);
            Controls.Add(_webView);

            Load += delegate { InitWebViewAsync(); };
        }

        private void LoadEmbeddedIcon()
        {
            try
            {
                Assembly asm = Assembly.GetExecutingAssembly();
                using (Stream stream = asm.GetManifestResourceStream("KotoStream.Windows.Assets.KotoStream.ico"))
                {
                    if (stream != null) Icon = new Icon(stream);
                }
            }
            catch
            {
                // Ignore icon failure
            }
        }

        private void ApplyDarkTitleBar()
        {
            try
            {
                int useDark = 1;
                DwmSetWindowAttribute(Handle, DWMWA_USE_IMMUTABLE_DARK_MODE, ref useDark, sizeof(int));
            }
            catch
            {
                // Ignore on older Windows versions
            }
        }

        private async void InitWebViewAsync()
        {
            try
            {
                string dataDir = Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                    "KotoStream",
                    "WebView2"
                );
                Directory.CreateDirectory(dataDir);

                CoreWebView2EnvironmentOptions options =
                    new CoreWebView2EnvironmentOptions("--autoplay-policy=no-user-gesture-required");
                CoreWebView2Environment env = await CoreWebView2Environment.CreateAsync(null, dataDir, options);
                await _webView.EnsureCoreWebView2Async(env);

                CoreWebView2Settings settings = _webView.CoreWebView2.Settings;
                settings.IsStatusBarEnabled = false;
                settings.AreDefaultContextMenusEnabled = true;
                settings.AreBrowserAcceleratorKeysEnabled = true;

                await _webView.CoreWebView2.AddScriptToExecuteOnDocumentCreatedAsync(
                    "window.KotoWindows = { platform: 'windows', version: '2.0.0' };"
                );

                _webView.CoreWebView2.ContainsFullScreenElementChanged += delegate
                {
                    SetFullscreen(_webView.CoreWebView2.ContainsFullScreenElement);
                };

                _webView.CoreWebView2.NewWindowRequested += delegate (object sender, CoreWebView2NewWindowRequestedEventArgs e)
                {
                    Uri uri;
                    if (Uri.TryCreate(e.Uri, UriKind.Absolute, out uri))
                    {
                        if (string.Equals(uri.Host, AppHost, StringComparison.OrdinalIgnoreCase))
                        {
                            e.Handled = true;
                            _webView.CoreWebView2.Navigate(e.Uri);
                            return;
                        }
                        e.Handled = true;
                    }
                };

                _webView.CoreWebView2.DocumentTitleChanged += delegate
                {
                    string t = _webView.CoreWebView2.DocumentTitle;
                    if (!string.IsNullOrWhiteSpace(t))
                    {
                        Text = t.IndexOf("KotoStream", StringComparison.OrdinalIgnoreCase) >= 0
                            ? t
                            : (t + " - KotoStream");
                    }
                };

                _webView.CoreWebView2.NavigationCompleted += delegate (object sender, CoreWebView2NavigationCompletedEventArgs e)
                {
                    if (_smokeTest)
                    {
                        SmokeTestPassed = e.IsSuccess;
                        Close();
                    }
                };

                _webView.KeyDown += delegate (object sender, KeyEventArgs e)
                {
                    if (e.KeyCode == Keys.F11)
                    {
                        e.Handled = true;
                        e.SuppressKeyPress = true;
                        SetFullscreen(!_isFullscreen);
                    }
                    else if (e.KeyCode == Keys.Escape && _isFullscreen)
                    {
                        e.Handled = true;
                        e.SuppressKeyPress = true;
                        SetFullscreen(false);
                    }
                    else if (e.KeyCode == Keys.F5)
                    {
                        e.Handled = true;
                        e.SuppressKeyPress = true;
                        _webView.Reload();
                    }
                    else if (e.KeyCode == Keys.T && e.Control && e.Shift)
                    {
                        e.Handled = true;
                        e.SuppressKeyPress = true;
                        ToggleTvModeInPage();
                    }
                };

                if (_smokeTest)
                {
                    Timer failSafe = new Timer();
                    failSafe.Interval = 18000;
                    failSafe.Tick += delegate
                    {
                        failSafe.Stop();
                        Close();
                    };
                    failSafe.Start();
                }

                _webView.CoreWebView2.Navigate(_initialUrl);
            }
            catch (WebView2RuntimeNotFoundException)
            {
                if (_smokeTest)
                {
                    Close();
                    return;
                }
                DialogResult res = MessageBox.Show(
                    "Microsoft Edge WebView2 Runtime is required to run KotoStream Desktop.\n\nOpen Microsoft's official WebView2 download page now?",
                    "KotoStream Desktop Setup",
                    MessageBoxButtons.YesNo,
                    MessageBoxIcon.Information
                );
                if (res == DialogResult.Yes)
                {
                    Process.Start(new ProcessStartInfo
                    {
                        FileName = "https://developer.microsoft.com/en-us/microsoft-edge/webview2/",
                        UseShellExecute = true
                    });
                }
                Close();
            }
            catch (Exception ex)
            {
                if (_smokeTest)
                {
                    Close();
                    return;
                }
                MessageBox.Show("Failed to initialize KotoStream Desktop:\n" + ex.Message, "KotoStream Error", MessageBoxButtons.OK, MessageBoxIcon.Error);
                Close();
            }
        }

        private void ToggleTvModeInPage()
        {
            try
            {
                _webView.ExecuteScriptAsync(
                    "(function(){ var cur = localStorage.getItem('kotostream_tv_mode_v1') === 'on'; localStorage.setItem('kotostream_tv_mode_v1', cur ? 'off' : 'on'); location.reload(); })();"
                );
            }
            catch
            {
                // Ignore before page ready
            }
        }

        private void SetFullscreen(bool enable)
        {
            if (enable == _isFullscreen) return;
            _isFullscreen = enable;
            if (enable)
            {
                _prevWindowState = WindowState;
                _prevBorderStyle = FormBorderStyle;
                _prevBounds = Bounds;
                WindowState = FormWindowState.Normal;
                FormBorderStyle = FormBorderStyle.None;
                WindowState = FormWindowState.Maximized;
            }
            else
            {
                FormBorderStyle = _prevBorderStyle;
                WindowState = _prevWindowState;
                if (_prevWindowState == FormWindowState.Normal && _prevBounds.Width > 0)
                {
                    Bounds = _prevBounds;
                }
            }
        }
    }
}