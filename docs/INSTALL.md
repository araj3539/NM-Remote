# Install NM Remote

[← Project home](../README.md) · [Latest release](https://github.com/araj3539/NM-Remote/releases/latest) · [Remote guide](../README.md#remote-guide)

Use **Homebrew Channel** for a TV-only installation or **webOS Dev Manager** to install the downloaded IPK from a computer. Both methods install the same application, `local.tv.nmremote`.

## Before you start

- An **LG ARM TV running webOS 4.x** with a working rooted homebrew setup. The reference device is an LG 32LM636BPTB on webOS 4.10.2. Compatibility with other models is unconfirmed.
- A working [Homebrew Channel](https://github.com/webosbrew/webos-homebrew-channel) installation with package installation available. These steps assume your TV is already configured. They do not require Developer Mode.
- An internet connection and a correct TV date and time. For either computer method, connect both devices to the same trusted network. Only the Dev Manager method needs an existing authorized SSH connection to the TV.
- Access to the service and permission to watch the content you select. The app does not provide a subscription.

> [!IMPORTANT]
> This is a native ARM package. A USB drive, the LG Content Store or the TV browser alone cannot install it. If you have a stock TV, review the [webOS Homebrew project](https://www.webosbrew.org/) for compatibility before proceeding.

## Install from Homebrew Channel

1. Open **Homebrew Channel** on the TV and select **Settings**.
2. Under **Repositories**, choose **Add repository**.
3. Enter this complete URL, including `https://` and `apps.json`, and confirm **Add repository**.

   ~~~text
   https://raw.githubusercontent.com/araj3539/NM-Remote/main/apps.json
   ~~~

4. Go back to the main catalogue. After it refreshes, open **NM Remote** from the added repository. Select **Install** or **Update**.
5. Wait for installation to finish. Select **Launch** or open **NM Remote** from LG Home.

This feed is maintained in this project. You can leave the default webOS Homebrew repository enabled. The feed supplies a versioned IPK address and its SHA-256 checksum.

> [!TIP]
> If the feed shows the previous version, wait five minutes and reopen Homebrew Channel. If the package stays on **Downloading**, use the [local feed](#use-a-local-feed) or [Dev Manager](#install-the-ipk-from-a-computer).

## Use a local feed

Use this method if the TV can reach your computer but the Homebrew Channel downloader cannot reach GitHub. It does not need SSH. Use a trusted private network because the local connection uses HTTP.

1. Install Python 3.10 or later on the computer. Save [homebrew.py](https://raw.githubusercontent.com/araj3539/NM-Remote/main/homebrew.py) to an empty folder using **Save link as**. Keep the `.py` extension.
2. From [the release page](https://github.com/araj3539/NM-Remote/releases/latest), download the ARM IPK and matching `.ipk.sha256` into that folder. Keep the original filenames.
3. Open a terminal in the folder and run the command below. On macOS or Linux, use `python3` if needed. Match the version in the filename to your download.

   ~~~sh
   python homebrew.py local.tv.nmremote_0.7.2_arm.ipk
   ~~~

4. Enter the TV’s local IPv4 address from its network settings. The helper checks the package checksum and displays a temporary repository URL. Leave the terminal open. If a firewall prompt appears, allow access only on your trusted private network.
5. In **Homebrew Channel → Settings → Repositories**, add the temporary URL. To avoid duplicate entries, remove the online NM Remote feed first if you added it. Return to the catalogue and install **NM Remote**.
6. Remove the temporary repository from Homebrew Channel settings. Press **Ctrl+C** in the terminal to stop the server. It also stops automatically after ten minutes. The app runs independently afterward.

The helper accepts connections only from the specified TV address and serves the package and feed metadata. It does not serve the rest of the folder. If setup fails, check the IP address and that TCP port 38062 is available on the computer.

## Install the IPK from a computer

1. Open [Releases](https://github.com/araj3539/NM-Remote/releases/latest). Under **Assets**, download the file ending in `_arm.ipk` and its matching `.ipk.sha256` file. GitHub’s source ZIP is for developers.
2. Verify the download using the instructions below.
3. Open [webOS Dev Manager](https://github.com/webosbrew/dev-manager-desktop/releases/latest). Select your configured rooted TV. To add an existing SSH connection, enter the TV’s local address, SSH port and username. Select the authentication method you already use with that TV. Keep your private key on your computer.
4. In **Apps**, click **Install**, select the downloaded IPK, and confirm. Wait for **NM Remote** to appear under **Installed**.
5. Open **NM Remote** from LG Home. You can disconnect the computer after installation.

### Verify the download

In the folder containing both files, run one of the following commands. Adjust the filename for other releases.

**Windows PowerShell**

~~~powershell
$file = 'local.tv.nmremote_0.7.2_arm.ipk'
$expected = ((Get-Content -Raw "$file.sha256") -split '\s+')[0]
if ((Get-FileHash $file -Algorithm SHA256).Hash -ne $expected) { throw 'Checksum mismatch' }
'Checksum matches'
~~~

**macOS**

~~~sh
shasum -a 256 -c local.tv.nmremote_0.7.2_arm.ipk.sha256
~~~

**Linux**

~~~sh
sha256sum -c local.tv.nmremote_0.7.2_arm.ipk.sha256
~~~

If the hashes differ, stop and download both files from the same release again.

## First launch

The app tries the shared TV sign-in once. If a keypad appears, follow the service’s instructions on the TV. **Yellow** refreshes the instructions. **Red** on Home returns to manual sign-in.

Go to **Search** with Green, enter a title and select **Find**. To use arrow navigation, press an arrow. To resume pointing, deliberately move or shake the remote. See the [button map](../README.md#remote-guide) for playback controls.

## Update or remove

- **Update** by reopening Homebrew Channel and selecting the new version, or install a newer IPK with the same application ID. Close NM Remote first. The session ends when the app restarts.
- **Remove** the app through LG Home’s app editing menu or Dev Manager’s installed apps list. Remove the custom repository separately in Homebrew Channel settings if you no longer want it listed.

## Troubleshooting

| Symptom | What to try |
| --- | --- |
| Repository fails to load | Check the URL, TV clock and internet access. Reopen Homebrew Channel. If GitHub is unreachable on your TV, use the computer method. |
| Installation fails | Check the checksum, available storage and your homebrew setup. Confirm the selected file ends in `.ipk`. |
| Dev Manager cannot connect | Confirm the TV is awake, both devices share a network and your existing SSH connection works. Do not share credentials in an issue. |
| No sign-in instructions | Check the clock and network, then press Yellow. The remote service may be unavailable. |
| Video fails or looks distorted | Try a different quality with Red. Select the same quality again to refresh the decoder. Check the [media requirements](../README.md#compatibility). |
| Pointer is hidden | After pressing a button, move the remote deliberately or shake it to re-enter pointer mode. |

For help, [open an issue](https://github.com/araj3539/NM-Remote/issues) with the TV model, webOS version, app version and steps to reproduce the problem. Omit private addresses, account data, codes and media links.
