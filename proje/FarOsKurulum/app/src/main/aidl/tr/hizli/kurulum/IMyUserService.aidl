package tr.hizli.kurulum;

interface IMyUserService {
    void setInstaller(String packageName, String installerPackageName);
    void execCommand(String command);
    void destroy();
    /** Telefonun ekran panelini kapatır / açar (telefon uyanık kalır, yansıtma sürer). Başarılıysa true. */
    boolean setDisplayPower(boolean on);
}
